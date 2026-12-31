pipeline {
    agent any

    options {
        buildDiscarder(logRotator(numToKeepStr: '30'))
        disableConcurrentBuilds()
        skipDefaultCheckout(true)
        timestamps()
        timeout(time: 90, unit: 'MINUTES')
    }

    tools {
        jdk 'jdk25'
        maven 'maven3'
    }

    parameters {
        booleanParam(
            name: 'FORCE_BUILD',
            defaultValue: false,
            description: 'Run CI even when the triggering commit is a Jenkins GitOps-only update'
        )
    }

    environment {
        AWS_REGION = 'ap-south-1'
        ECR_REPOSITORY = 'my-java-app'
        TRIVY_IMAGE = 'aquasec/trivy@sha256:6c905f47039ccead7e05e9c452b9a880e02d5a410d7eb6b70fa71fd9f7f54a36'
        GITOPS_BRANCH = 'main'
        GITOPS_CREDENTIALS_ID = 'gitops-github-token'
        GITOPS_COMMIT_AUTHOR_NAME = 'Jenkins CI'
        GITOPS_COMMIT_AUTHOR_EMAIL = 'jenkins@localhost'
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
                script {
                    def appCommitSha = sh(
                        returnStdout: true,
                        script: 'git rev-parse --verify HEAD'
                    ).trim()
                    if (!(appCommitSha ==~ /[0-9a-f]{40}/)) {
                        error("Checkout did not produce a full Git commit SHA (captured ${appCommitSha.length()} characters).")
                    }
                    env.APP_COMMIT_SHA = appCommitSha
                    def commitSubject = sh(
                        returnStdout: true,
                        script: 'git log -1 --format=%s'
                    ).trim()
                    def commitAuthorName = sh(
                        returnStdout: true,
                        script: 'git log -1 --format=%an'
                    ).trim()
                    def commitAuthorEmail = sh(
                        returnStdout: true,
                        script: 'git log -1 --format=%ae'
                    ).trim()
                    env.SKIP_GITOPS_COMMIT =
                        commitSubject.startsWith('chore(gitops): deploy ') &&
                        commitAuthorName == env.GITOPS_COMMIT_AUTHOR_NAME &&
                        commitAuthorEmail == env.GITOPS_COMMIT_AUTHOR_EMAIL
                            ? 'true'
                            : 'false'
                    echo "Checked out application commit ${appCommitSha}."
                    if (env.SKIP_GITOPS_COMMIT == 'true' && !params.FORCE_BUILD) {
                        echo 'Skipping CI for a Jenkins-authored GitOps-only commit to prevent a trigger loop.'
                    }
                }
            }
        }

        stage('Application CI and GitOps release') {
            when {
                expression {
                    env.SKIP_GITOPS_COMMIT != 'true' || params.FORCE_BUILD
                }
            }
            stages {
        stage('Validate environment') {
            steps {
                script {
                    def requestedBranch = env.BRANCH_NAME ?: env.GIT_BRANCH
                    if (!requestedBranch) {
                        error('Jenkins did not expose the source branch; refusing a production release.')
                    }
                    def sourceBranch = requestedBranch
                    sourceBranch = sourceBranch.replaceFirst(/^refs\/remotes\/origin\//, '')
                    sourceBranch = sourceBranch.replaceFirst(/^refs\/heads\//, '')
                    sourceBranch = sourceBranch.replaceFirst(/^origin\//, '')
                    if (sourceBranch != env.GITOPS_BRANCH) {
                        error("Production releases are allowed only from ${env.GITOPS_BRANCH}; Jenkins selected ${sourceBranch}.")
                    }
                    env.SOURCE_BRANCH = sourceBranch
                }

                sh '''#!/usr/bin/env bash
set -euo pipefail

test -f pom.xml
test -f Dockerfile
test -f .dockerignore
test -d src/main/java
test -d src/test/java

JAVA_MAJOR="$(java -XshowSettings:properties -version 2>&1 \
    | awk -F'= ' '/java.specification.version/ { print $2; exit }')"
if [[ "$JAVA_MAJOR" != "25" ]]; then
    echo "This project targets Java 25; the Jenkins agent is using Java ${JAVA_MAJOR:-unknown}." >&2
    exit 1
fi

java -version
mvn -version

command -v aws >/dev/null
command -v docker >/dev/null
command -v helm >/dev/null
command -v yq >/dev/null
command -v kubectl >/dev/null
docker buildx version >/dev/null
YQ_VERSION="$(yq --version)"
if [[ "$YQ_VERSION" != *"version v4."* && "$YQ_VERSION" != *"version 4."* ]]; then
    echo "Mike Farah yq v4 is required; found: $YQ_VERSION" >&2
    exit 1
fi
docker run --rm "$TRIVY_IMAGE" --version

docker info >/dev/null
'''

                script {
                    def appManifest = 'argocd/my-java-app-application.yaml'
                    if (!fileExists(appManifest)) {
                        error("Argo CD Application manifest not found: ${appManifest}.")
                    }

                    def gitopsUrl = sh(
                        returnStdout: true,
                        script: "yq -r '.spec.source.repoURL // \"\"' ${appManifest}"
                    ).trim()
                    def targetRevision = sh(
                        returnStdout: true,
                        script: "yq -r '.spec.source.targetRevision // \"\"' ${appManifest}"
                    ).trim()
                    def chartPath = sh(
                        returnStdout: true,
                        script: "yq -r '.spec.source.path // \"\"' ${appManifest}"
                    ).trim()
                    def valuesOutput = sh(
                        returnStdout: true,
                        script: "yq -r '(.spec.source.helm.valueFiles // [])[]' ${appManifest}"
                    ).trim()
                    def valuesFiles = valuesOutput ? valuesOutput.readLines() : []

                    if (!(gitopsUrl ==~ /^https:\/\/github\.com\/[A-Za-z0-9_.-]+\/[A-Za-z0-9_.-]+(?:\.git)?$/) ||
                        gitopsUrl.contains('..')) {
                        error('Argo CD repoURL must be a GitHub HTTPS clone URL without embedded credentials.')
                    }
                    if (targetRevision != env.GITOPS_BRANCH) {
                        error("Argo CD targetRevision must be ${env.GITOPS_BRANCH}; found ${targetRevision ?: 'empty'}.")
                    }
                    if (!chartPath ||
                        chartPath.startsWith('/') ||
                        chartPath.contains('\\') ||
                        chartPath.split('/').any { it in ['', '.', '..'] }) {
                        error('Argo CD source.path must be a safe relative chart path.')
                    }
                    if (valuesFiles.count { it == 'values-production.yaml' } != 1) {
                        error('Argo CD must consume values-production.yaml exactly once.')
                    }

                    env.GITOPS_REPO_URL = gitopsUrl
                    env.GITOPS_CHART_PATH = chartPath
                    env.GITOPS_VALUES_FILE = "${chartPath}/values-production.yaml"

                    writeFile file: '.git-askpass.sh', text: '''#!/bin/sh
case "${1:-}" in
  *sername*) printf '%s\\n' "${GITOPS_GIT_USERNAME:?}" ;;
  *assword*) printf '%s\\n' "${GITOPS_GIT_TOKEN:?}" ;;
  *) exit 1 ;;
esac
'''
                    sh 'chmod 700 .git-askpass.sh'
                }

                withCredentials([usernamePassword(
                    credentialsId: env.GITOPS_CREDENTIALS_ID,
                    usernameVariable: 'GITOPS_GIT_USERNAME',
                    passwordVariable: 'GITOPS_GIT_TOKEN'
                )]) {
                    sh '''#!/usr/bin/env bash
set -euo pipefail
set +x
export GIT_ASKPASS="$WORKSPACE/.git-askpass.sh"
export GIT_TERMINAL_PROMPT=0
git ls-remote --exit-code "$GITOPS_REPO_URL" "refs/heads/$GITOPS_BRANCH" >/dev/null
'''
                }
            }
        }

        stage('Maven clean') {
            steps {
                sh 'mvn -B -ntp clean'
            }
        }

        stage('Compile') {
            steps {
                sh 'mvn -B -ntp -DskipTests compile'
            }
        }

        stage('Unit tests') {
            steps {
                sh 'mvn -B -ntp test'
            }
            post {
                always {
                    junit testResults: 'target/surefire-reports/*.xml', allowEmptyResults: true
                }
            }
        }

        stage('JaCoCo coverage') {
            steps {
                sh 'test -s target/site/jacoco/jacoco.xml'
            }
        }

        stage('Maven package') {
            steps {
                sh 'mvn -B -ntp -DskipTests package'
                sh 'test -s target/habit-tracker.jar'
            }
        }

        stage('SonarQube analysis') {
            steps {
                withSonarQubeEnv('SonarQube') {
                    sh '''#!/usr/bin/env bash
set -euo pipefail
set +x
: "${SONAR_AUTH_TOKEN:?Configure a token on the Jenkins SonarQube installation named SonarQube}"
export SONAR_TOKEN="$SONAR_AUTH_TOKEN"
mvn -B -ntp sonar:sonar
unset SONAR_TOKEN
'''
                }
            }
        }

        stage('Quality Gate') {
            steps {
                timeout(time: 10, unit: 'MINUTES') {
                    script {
                        def qualityGate = waitForQualityGate(abortPipeline: true)
                        echo "SonarQube Quality Gate: ${qualityGate.status}"
                    }
                }
            }
        }

        stage('Docker build') {
            steps {
                sh '''#!/usr/bin/env bash
set -euo pipefail
: "${APP_COMMIT_SHA:?Checkout did not export APP_COMMIT_SHA}"
if [[ ! "$APP_COMMIT_SHA" =~ ^[0-9a-f]{40}$ ]]; then
    echo "APP_COMMIT_SHA must be a full 40-character Git commit SHA." >&2
    exit 1
fi
docker buildx build --platform linux/amd64 --provenance=false --load --pull \
    --label "org.opencontainers.image.revision=$APP_COMMIT_SHA" \
    --label "ci.jenkins.build-number=$BUILD_NUMBER" \
    --tag "$ECR_REPOSITORY:ci-$BUILD_NUMBER" .
'''
            }
        }

        stage('Docker image validation') {
            steps {
                sh '''#!/usr/bin/env bash
set -euo pipefail
IMAGE_REF="$ECR_REPOSITORY:ci-$BUILD_NUMBER"
IMAGE_USER="$(docker image inspect --format '{{.Config.User}}' "$IMAGE_REF")"
EXPOSED_PORTS="$(docker image inspect --format '{{json .Config.ExposedPorts}}' "$IMAGE_REF")"
HEALTHCHECK="$(docker image inspect --format '{{json .Config.Healthcheck.Test}}' "$IMAGE_REF")"
IMAGE_REVISION="$(docker image inspect --format '{{ index .Config.Labels "org.opencontainers.image.revision" }}' "$IMAGE_REF")"

if [[ "$IMAGE_USER" != "10001:10001" ]]; then
    echo "The runtime image must run as UID:GID 10001:10001; found ${IMAGE_USER:-unset}." >&2
    exit 1
fi
if [[ "$EXPOSED_PORTS" != *"8080/tcp"* ]]; then
    echo "The runtime image does not expose port 8080/tcp." >&2
    exit 1
fi
if [[ "$HEALTHCHECK" != *"/actuator/health"* ]]; then
    echo "The runtime image has no Actuator health check." >&2
    exit 1
fi
if [[ "$IMAGE_REVISION" != "$APP_COMMIT_SHA" ]]; then
    echo "The image source revision label does not match the checked-out commit." >&2
    exit 1
fi
echo "Validated image config: user=$IMAGE_USER ports=$EXPOSED_PORTS healthcheck=$HEALTHCHECK"

CONTAINER_NAME="habit-tracker-smoke-$BUILD_NUMBER"
docker run --detach --rm --name "$CONTAINER_NAME" \
    --publish 127.0.0.1::8080 "$IMAGE_REF" >/dev/null
trap 'docker stop "$CONTAINER_NAME" >/dev/null' EXIT
HOST_PORT="$(docker port "$CONTAINER_NAME" 8080/tcp | awk -F: '{print $NF}')"
if [[ ! "$HOST_PORT" =~ ^[0-9]+$ ]]; then
    echo "Docker did not publish a valid local port for the smoke test." >&2
    exit 1
fi

for attempt in {1..30}; do
    if curl --silent --fail "http://127.0.0.1:$HOST_PORT/actuator/health" >/dev/null; then
        break
    fi
    if [[ "$attempt" -eq 30 ]]; then
        echo "The container did not become healthy within 60 seconds." >&2
        exit 1
    fi
    sleep 2
done

curl --silent --show-error --fail "http://127.0.0.1:$HOST_PORT/actuator/health"
curl --silent --show-error --fail "http://127.0.0.1:$HOST_PORT/api/habits" >/dev/null
'''
            }
        }

        stage('Container security scan') {
            steps {
                sh '''#!/usr/bin/env bash
set -euo pipefail
IMAGE_REF="$ECR_REPOSITORY:ci-$BUILD_NUMBER"
REPORT="target/trivy-image-scan.json"
TRIVY_CACHE="$WORKSPACE/.trivy-cache"
mkdir -p target
mkdir -p "$TRIVY_CACHE"

docker run --rm \
    --volume /var/run/docker.sock:/var/run/docker.sock \
    --volume "$WORKSPACE/target:/workspace/target" \
    --volume "$TRIVY_CACHE:/root/.cache" \
    --env DOCKER_HOST=unix:///var/run/docker.sock \
    "$TRIVY_IMAGE" image --timeout 15m --scanners vuln --format json \
    --output "/workspace/$REPORT" "$IMAGE_REF"
docker run --rm \
    --volume /var/run/docker.sock:/var/run/docker.sock \
    --volume "$TRIVY_CACHE:/root/.cache" \
    --env DOCKER_HOST=unix:///var/run/docker.sock \
    "$TRIVY_IMAGE" image --timeout 15m --scanners vuln --severity HIGH,CRITICAL --exit-code 1 "$IMAGE_REF"
echo "Trivy found no high or critical vulnerabilities in $IMAGE_REF."
'''
            }
        }

        stage('Generate immutable image tag') {
            steps {
                script {
                    env.IMAGE_TAG = env.APP_COMMIT_SHA
                }
                sh '''#!/usr/bin/env bash
set -euo pipefail
docker tag "$ECR_REPOSITORY:ci-$BUILD_NUMBER" "$ECR_REPOSITORY:$IMAGE_TAG"
'''
                echo "Using full source commit SHA as the image tag: ${env.IMAGE_TAG}"
            }
        }

        stage('ECR authentication') {
            steps {
                script {
                    def repositoryUri = sh(
                        returnStdout: true,
                        script: 'aws ecr describe-repositories --repository-names "$ECR_REPOSITORY" --region "$AWS_REGION" --query "repositories[0].repositoryUri" --output text'
                    ).trim()
                    if (!(repositoryUri ==~ /^[0-9]{12}\.dkr\.ecr\.ap-south-1\.amazonaws\.com\/my-java-app$/)) {
                        error('AWS returned an unexpected ECR repository URI.')
                    }

                    def repositoryMutability = sh(
                        returnStdout: true,
                        script: 'aws ecr describe-repositories --repository-names "$ECR_REPOSITORY" --region "$AWS_REGION" --query "repositories[0].imageTagMutability" --output text'
                    ).trim()
                    if (repositoryMutability != 'IMMUTABLE') {
                        error('The ECR repository must use IMMUTABLE image tags before this pipeline can publish images.')
                    }

                    def scanFilters = sh(
                        returnStdout: true,
                        script: '''aws ecr get-registry-scanning-configuration --region "$AWS_REGION" --query "scanningConfiguration.rules[?scanFrequency=='SCAN_ON_PUSH'].repositoryFilters[].filter" --output text'''
                    ).trim().tokenize()
                    if (!(scanFilters.contains(env.ECR_REPOSITORY) || scanFilters.contains('*'))) {
                        error('ECR basic scan-on-push must cover the application repository before publishing.')
                    }

                    env.IMAGE_REPOSITORY = repositoryUri
                    env.ECR_REGISTRY = repositoryUri.substring(0, repositoryUri.indexOf('/'))
                    env.DOCKER_CONFIG = "${env.WORKSPACE}/.docker-config"

                    def existingTag = sh(
                        returnStdout: true,
                        script: 'aws ecr list-images --repository-name "$ECR_REPOSITORY" --region "$AWS_REGION" --filter tagStatus=TAGGED --query "imageIds[?imageTag==\'${IMAGE_TAG}\'].imageTag | [0]" --output text'
                    ).trim()
                    env.ECR_TAG_EXISTS = existingTag == env.IMAGE_TAG ? 'true' : 'false'
                }

                sh '''#!/usr/bin/env bash
set -euo pipefail
set +x
install -d -m 700 "$DOCKER_CONFIG"
aws ecr get-login-password --region "$AWS_REGION" \
    | docker login --username AWS --password-stdin "$ECR_REGISTRY"
'''
            }
        }

        stage('Push Docker image') {
            steps {
                script {
                    if (env.ECR_TAG_EXISTS == 'true') {
                        sh '''#!/usr/bin/env bash
set -euo pipefail
docker pull "$IMAGE_REPOSITORY:$IMAGE_TAG"
REMOTE_REVISION="$(docker image inspect \
    --format '{{ index .Config.Labels "org.opencontainers.image.revision" }}' \
    "$IMAGE_REPOSITORY:$IMAGE_TAG")"
if [[ "$REMOTE_REVISION" != "$APP_COMMIT_SHA" ]]; then
    echo "The immutable ECR tag exists but does not identify this source commit." >&2
    exit 1
fi
echo "The immutable image tag already exists for this commit; skipping duplicate push."
'''
                    } else {
                        sh '''#!/usr/bin/env bash
set -euo pipefail
docker tag "$ECR_REPOSITORY:$IMAGE_TAG" "$IMAGE_REPOSITORY:$IMAGE_TAG"
docker push "$IMAGE_REPOSITORY:$IMAGE_TAG"
'''
                    }
                }
            }
        }

        stage('ECR image scan') {
            steps {
                script {
                    def imageDigest = sh(
                        returnStdout: true,
                        script: 'aws ecr describe-images --repository-name "$ECR_REPOSITORY" --image-ids imageTag="$IMAGE_TAG" --region "$AWS_REGION" --query "imageDetails[0].imageDigest" --output text'
                    ).trim()
                    def imageMediaType = sh(
                        returnStdout: true,
                        script: 'aws ecr describe-images --repository-name "$ECR_REPOSITORY" --image-ids imageTag="$IMAGE_TAG" --region "$AWS_REGION" --query "imageDetails[0].imageManifestMediaType" --output text'
                    ).trim()
                    if (!(imageDigest ==~ /^sha256:[0-9a-f]{64}$/)) {
                        error('ECR did not return a valid digest for the immutable image tag.')
                    }
                    if (imageMediaType.contains('image.index') || imageMediaType.contains('manifest.list')) {
                        error("ECR image uses an index/list manifest that basic scanning cannot scan: ${imageMediaType}.")
                    }
                    env.IMAGE_DIGEST = imageDigest
                    env.IMAGE_MANIFEST_MEDIA_TYPE = imageMediaType
                }

                sh '''#!/usr/bin/env bash
set -euo pipefail

SCAN_STATUS=""
for attempt in {1..24}; do
    SCAN_STATUS="$(aws ecr describe-image-scan-findings \
        --repository-name "$ECR_REPOSITORY" \
        --image-id imageTag="$IMAGE_TAG" \
        --region "$AWS_REGION" \
        --query "imageScanStatus.status" \
        --output text)"
    if [[ "$SCAN_STATUS" == "COMPLETE" ]]; then
        break
    fi
    if [[ "$SCAN_STATUS" == "FAILED" || "$SCAN_STATUS" == "UNSUPPORTED_IMAGE" ]]; then
        echo "ECR scan did not complete successfully: $SCAN_STATUS" >&2
        exit 1
    fi
    sleep 5
done
if [[ "$SCAN_STATUS" != "COMPLETE" ]]; then
    echo "ECR image scan did not complete within 120 seconds (status: ${SCAN_STATUS:-unknown})." >&2
    exit 1
fi

CRITICAL_COUNT="$(aws ecr describe-image-scan-findings \
    --repository-name "$ECR_REPOSITORY" \
    --image-id imageTag="$IMAGE_TAG" \
    --region "$AWS_REGION" \
    --query "imageScanFindings.findingSeverityCounts.CRITICAL" \
    --output text)"
HIGH_COUNT="$(aws ecr describe-image-scan-findings \
    --repository-name "$ECR_REPOSITORY" \
    --image-id imageTag="$IMAGE_TAG" \
    --region "$AWS_REGION" \
    --query "imageScanFindings.findingSeverityCounts.HIGH" \
    --output text)"
[[ "$CRITICAL_COUNT" == "None" ]] && CRITICAL_COUNT=0
[[ "$HIGH_COUNT" == "None" ]] && HIGH_COUNT=0
if [[ ! "$CRITICAL_COUNT" =~ ^[0-9]+$ || ! "$HIGH_COUNT" =~ ^[0-9]+$ ]]; then
    echo "ECR returned invalid vulnerability counts." >&2
    exit 1
fi
echo "ECR scan for $IMAGE_REPOSITORY@$IMAGE_DIGEST: critical=$CRITICAL_COUNT high=$HIGH_COUNT"
if (( CRITICAL_COUNT > 0 || HIGH_COUNT > 0 )); then
    aws ecr describe-image-scan-findings \
        --repository-name "$ECR_REPOSITORY" \
        --image-id imageTag="$IMAGE_TAG" \
        --region "$AWS_REGION" \
        --query "imageScanFindings.findings[?severity=='CRITICAL' || severity=='HIGH'].[name,uri]" \
        --output table
    echo "Refusing to update GitOps while the image has critical or high findings." >&2
    exit 1
fi
'''
            }
        }

        stage('Clone GitOps repository') {
            steps {
                dir('gitops') {
                    deleteDir()
                    withCredentials([usernamePassword(
                        credentialsId: env.GITOPS_CREDENTIALS_ID,
                        usernameVariable: 'GITOPS_GIT_USERNAME',
                        passwordVariable: 'GITOPS_GIT_TOKEN'
                    )]) {
                        sh '''#!/usr/bin/env bash
set -euo pipefail
set +x
export GIT_ASKPASS="$WORKSPACE/.git-askpass.sh"
export GIT_TERMINAL_PROMPT=0
git clone --branch "$GITOPS_BRANCH" --single-branch "$GITOPS_REPO_URL" .
'''
                    }
                }
            }
        }

        stage('Update Helm values') {
            steps {
                dir('gitops') {
                    script {
                        if (!fileExists("${env.GITOPS_CHART_PATH}/Chart.yaml") ||
                            !fileExists(env.GITOPS_VALUES_FILE)) {
                            error("GitOps chart or Argo CD production values file not found under ${env.GITOPS_CHART_PATH}.")
                        }

                        sh '''#!/usr/bin/env bash
set -euo pipefail
yq -e 'has("image") and (.image | has("repository")) and (.image | has("tag")) and (.image | has("digest"))' \
    "$GITOPS_VALUES_FILE" >/dev/null
'''

                        def currentRepository = sh(
                            returnStdout: true,
                            script: '''yq -r '.image.repository // ""' "$GITOPS_VALUES_FILE"'''
                        ).trim()
                        def currentTag = sh(
                            returnStdout: true,
                            script: '''yq -r '.image.tag // ""' "$GITOPS_VALUES_FILE"'''
                        ).trim()
                        def currentDigest = sh(
                            returnStdout: true,
                            script: '''yq -r '.image.digest // ""' "$GITOPS_VALUES_FILE"'''
                        ).trim()

                        if (currentRepository == env.IMAGE_REPOSITORY &&
                            currentDigest == env.IMAGE_DIGEST &&
                            currentTag.isEmpty()) {
                            env.GITOPS_CHANGE_REQUIRED = 'false'
                            echo 'GitOps image repository and digest are already current; no file change is needed.'
                        } else {
                            sh '''#!/usr/bin/env bash
set -euo pipefail
export IMAGE_REPOSITORY IMAGE_DIGEST
yq -i '.image.repository = strenv(IMAGE_REPOSITORY) | .image.digest = strenv(IMAGE_DIGEST) | .image.tag = ""' \
    "$GITOPS_VALUES_FILE"
'''
                            env.GITOPS_CHANGE_REQUIRED = 'true'
                        }
                    }
                }
            }
        }

        stage('Validate updated Helm configuration') {
            steps {
                dir('gitops') {
                    sh '''#!/usr/bin/env bash
set -euo pipefail
helm lint "$GITOPS_CHART_PATH" --values "$GITOPS_VALUES_FILE"

RENDERED_IMAGE="$(helm template jenkins-validation "$GITOPS_CHART_PATH" \
    --values "$GITOPS_VALUES_FILE" \
    | yq -r 'select(.kind == "Deployment") | .spec.template.spec.containers[].image')"
EXPECTED_IMAGE="$IMAGE_REPOSITORY@$IMAGE_DIGEST"
if [[ "$RENDERED_IMAGE" != "$EXPECTED_IMAGE" ]]; then
    echo "Rendered Deployment image does not match the published immutable digest." >&2
    exit 1
fi
'''
                }
            }
        }

        stage('Commit GitOps change') {
            when {
                expression {
                    env.GITOPS_CHANGE_REQUIRED == 'true'
                }
            }
            steps {
                dir('gitops') {
                    sh '''#!/usr/bin/env bash
set -euo pipefail
git add -- "$GITOPS_VALUES_FILE"
STAGED_FILES="$(git diff --cached --name-only)"
if [[ "$STAGED_FILES" != "$GITOPS_VALUES_FILE" ]]; then
    echo "Refusing to commit unexpected GitOps files." >&2
    exit 1
fi
git diff --cached --check
git config user.name "$GITOPS_COMMIT_AUTHOR_NAME"
git config user.email "$GITOPS_COMMIT_AUTHOR_EMAIL"
git commit -m "chore(gitops): deploy $IMAGE_TAG"
'''
                    script {
                        env.GITOPS_COMMIT_CREATED = 'true'
                    }
                }
            }
        }

        stage('Push GitOps change') {
            when {
                expression {
                    env.GITOPS_COMMIT_CREATED == 'true'
                }
            }
            steps {
                dir('gitops') {
                    withCredentials([usernamePassword(
                        credentialsId: env.GITOPS_CREDENTIALS_ID,
                        usernameVariable: 'GITOPS_GIT_USERNAME',
                        passwordVariable: 'GITOPS_GIT_TOKEN'
                    )]) {
                        sh '''#!/usr/bin/env bash
set -euo pipefail
set +x
export GIT_ASKPASS="$WORKSPACE/.git-askpass.sh"
export GIT_TERMINAL_PROMPT=0
git push origin "HEAD:$GITOPS_BRANCH"
'''
                    }
                }
            }
        }

        stage('Post-sync rollout verification') {
            steps {
                sh '''#!/usr/bin/env bash
set -euo pipefail
: "${IMAGE_REPOSITORY:?Image repository is unavailable}"
: "${IMAGE_DIGEST:?Image digest is unavailable}"

KUBECONFIG="$WORKSPACE/.kube/config"
install -d -m 700 "$(dirname "$KUBECONFIG")"
aws eks update-kubeconfig \
    --region "$AWS_REGION" \
    --name my-java-app-eks \
    --kubeconfig "$KUBECONFIG" >/dev/null
export KUBECONFIG

for attempt in {1..60}; do
    ARGO_STATUS="$(kubectl get application my-java-app -n argocd \
        -o jsonpath='{.status.sync.status}{" "}{.status.health.status}')"
    if [[ "$ARGO_STATUS" == "Synced Healthy" ]]; then
        break
    fi
    if [[ "$attempt" -eq 60 ]]; then
        echo "Argo CD did not report Synced/Healthy within 10 minutes (status: ${ARGO_STATUS:-unknown})." >&2
        exit 1
    fi
    sleep 10
done

EXPECTED_IMAGE="$IMAGE_REPOSITORY@$IMAGE_DIGEST"
ACTUAL_IMAGE="$(kubectl get deployment my-java-app-my-java-app -n my-java-app \
    -o jsonpath='{.spec.template.spec.containers[0].image}')"
if [[ "$ACTUAL_IMAGE" != "$EXPECTED_IMAGE" ]]; then
    echo "Deployment image does not match the GitOps-approved digest." >&2
    echo "Expected: $EXPECTED_IMAGE" >&2
    echo "Actual:   ${ACTUAL_IMAGE:-unset}" >&2
    exit 1
fi

kubectl rollout status deployment/my-java-app-my-java-app \
    -n my-java-app --timeout=10m
REPLICA_COUNTS="$(kubectl get deployment my-java-app-my-java-app -n my-java-app \
    -o jsonpath='{.status.readyReplicas}{" "}{.spec.replicas}')"
READY_REPLICAS="${REPLICA_COUNTS%% *}"
DESIRED_REPLICAS="${REPLICA_COUNTS##* }"
if [[ ! "$READY_REPLICAS" =~ ^[0-9]+$ ||
      ! "$DESIRED_REPLICAS" =~ ^[0-9]+$ ||
      "$READY_REPLICAS" -ne "$DESIRED_REPLICAS" ]]; then
    echo "Deployment replicas are not all ready (ready/desired: ${REPLICA_COUNTS:-unknown})." >&2
    exit 1
fi

ENDPOINTS="$(kubectl get endpoints my-java-app-my-java-app -n my-java-app \
    -o jsonpath='{.subsets[0].addresses[0].ip}')"
if [[ -z "$ENDPOINTS" ]]; then
    echo "The application Service has no ready endpoints." >&2
    exit 1
fi
echo "Verified Argo CD, deployment digest, rollout, and service endpoints: $EXPECTED_IMAGE"
'''
            }
        }

        stage('Publish test reports') {
            steps {
                archiveArtifacts(
                    artifacts: 'target/habit-tracker.jar,target/surefire-reports/*.xml,target/site/jacoco/**,target/trivy-image-scan.json',
                    allowEmptyArchive: true,
                    fingerprint: true
                )
            }
        }

        stage('Final pipeline summary') {
            steps {
                echo "Build ${env.BUILD_NUMBER}: source ${env.APP_COMMIT_SHA}, image ${env.IMAGE_REPOSITORY}@${env.IMAGE_DIGEST}, GitOps update ${env.GITOPS_COMMIT_CREATED == 'true' ? 'pushed' : 'not required'}."
            }
        }
            }
        }
    }

    post {
        always {
            script {
                echo "Pipeline result: ${currentBuild.currentResult}; source commit: ${env.APP_COMMIT_SHA ?: 'unknown'}; image tag: ${env.IMAGE_TAG ?: 'not built'}; image digest: ${env.IMAGE_DIGEST ?: 'not published'}; GitOps commit: ${env.GITOPS_COMMIT_CREATED ?: 'false'}; GitOps-only commit skipped: ${env.SKIP_GITOPS_COMMIT ?: 'false'}."
            }
        }
        unsuccessful {
            archiveArtifacts(
                artifacts: 'target/habit-tracker.jar,target/surefire-reports/*.xml,target/site/jacoco/**,target/trivy-image-scan.json',
                allowEmptyArchive: true,
                fingerprint: true
            )
        }
        cleanup {
            cleanWs(deleteDirs: true, notFailBuild: true)
        }
    }
}
