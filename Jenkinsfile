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
        string(
            name: 'GITOPS_REPO_URL',
            defaultValue: '',
            trim: true,
            description: 'SSH clone URL for the separate GitOps repository'
        )
        string(
            name: 'GITOPS_CHART_PATH',
            defaultValue: 'apps/my-java-app',
            trim: true,
            description: 'Chart directory within the GitOps repository'
        )
    }

    environment {
        AWS_REGION = 'ap-south-1'
        ECR_REPOSITORY = 'my-java-app'
        GITOPS_BRANCH = 'main'
        GITOPS_CREDENTIALS_ID = 'gitops-ssh'
        GITOPS_COMMIT_AUTHOR_NAME = 'Jenkins CI'
        GITOPS_COMMIT_AUTHOR_EMAIL = 'jenkins@localhost'
        APP_COMMIT_SHA = ''
        IMAGE_TAG = ''
        IMAGE_REPOSITORY = ''
        ECR_REGISTRY = ''
        ECR_TAG_EXISTS = 'false'
        GITOPS_VALUES_FILE = ''
        GITOPS_CHANGE_REQUIRED = 'false'
        GITOPS_COMMIT_CREATED = 'false'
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
                    echo "Checked out application commit ${appCommitSha}."
                }
            }
        }

        stage('Validate environment') {
            steps {
                script {
                    def gitopsUrl = params.GITOPS_REPO_URL.trim()
                    if (!(gitopsUrl ==~ /^(git@github\.com:[A-Za-z0-9_.-]+\/[A-Za-z0-9_.-]+(?:\.git)?|ssh:\/\/git@github\.com\/[A-Za-z0-9_.-]+\/[A-Za-z0-9_.-]+(?:\.git)?)$/) ||
                        gitopsUrl.contains('..')) {
                        error('GITOPS_REPO_URL must be a GitHub SSH clone URL without embedded credentials.')
                    }

                    def chartPath = params.GITOPS_CHART_PATH.trim()
                    if (!chartPath ||
                        chartPath.startsWith('/') ||
                        chartPath.contains('\\') ||
                        chartPath.split('/').any { it in ['', '.', '..'] }) {
                        error('GITOPS_CHART_PATH must be a safe relative path within the GitOps repository.')
                    }

                    env.GITOPS_REPO_URL = gitopsUrl
                    env.GITOPS_CHART_PATH = chartPath
                    env.GITOPS_VALUES_FILE = "${chartPath}/values.yaml"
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
YQ_VERSION="$(yq --version)"
if [[ "$YQ_VERSION" != *"version v4."* && "$YQ_VERSION" != *"version 4."* ]]; then
    echo "Mike Farah yq v4 is required; found: $YQ_VERSION" >&2
    exit 1
fi

docker info >/dev/null
'''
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
                sh 'mvn -B -ntp jacoco:report'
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
docker build --pull \
    --label "org.opencontainers.image.revision=$APP_COMMIT_SHA" \
    --label "ci.jenkins.build-number=$BUILD_NUMBER" \
    --tag "$ECR_REPOSITORY:ci-$BUILD_NUMBER" .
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

                    env.IMAGE_REPOSITORY = repositoryUri
                    env.ECR_REGISTRY = repositoryUri.substring(0, repositoryUri.indexOf('/'))

                    def existingTag = sh(
                        returnStdout: true,
                        script: 'aws ecr list-images --repository-name "$ECR_REPOSITORY" --region "$AWS_REGION" --filter tagStatus=TAGGED --query "imageIds[?imageTag==\'${IMAGE_TAG}\'].imageTag | [0]" --output text'
                    ).trim()
                    env.ECR_TAG_EXISTS = existingTag == env.IMAGE_TAG ? 'true' : 'false'
                }

                sh '''#!/usr/bin/env bash
set -euo pipefail
set +x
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

        stage('Clone GitOps repository') {
            steps {
                dir('gitops') {
                    deleteDir()
                    sshagent(credentials: [env.GITOPS_CREDENTIALS_ID]) {
                        sh '''#!/usr/bin/env bash
set -euo pipefail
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
                            error("GitOps chart or values file not found under ${env.GITOPS_CHART_PATH}.")
                        }

                        sh '''#!/usr/bin/env bash
set -euo pipefail
yq -e 'has("image") and (.image | has("repository")) and (.image | has("tag"))' \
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

                        if (currentRepository == env.IMAGE_REPOSITORY && currentTag == env.IMAGE_TAG) {
                            env.GITOPS_CHANGE_REQUIRED = 'false'
                            echo 'GitOps image repository and tag are already current; no file change is needed.'
                        } else {
                            sh '''#!/usr/bin/env bash
set -euo pipefail
export IMAGE_REPOSITORY IMAGE_TAG
yq -i '.image.repository = strenv(IMAGE_REPOSITORY) | .image.tag = strenv(IMAGE_TAG)' \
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
EXPECTED_IMAGE="$IMAGE_REPOSITORY:$IMAGE_TAG"
if [[ "$RENDERED_IMAGE" != "$EXPECTED_IMAGE" ]]; then
    echo "Rendered Deployment image does not match the published image reference." >&2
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
                    sshagent(credentials: [env.GITOPS_CREDENTIALS_ID]) {
                        sh 'git push origin "HEAD:$GITOPS_BRANCH"'
                    }
                }
            }
        }

        stage('Publish test reports') {
            steps {
                archiveArtifacts(
                    artifacts: 'target/habit-tracker.jar,target/surefire-reports/*.xml,target/site/jacoco/**',
                    allowEmptyArchive: true,
                    fingerprint: true
                )
            }
        }

        stage('Final pipeline summary') {
            steps {
                echo "Build ${env.BUILD_NUMBER}: source ${env.APP_COMMIT_SHA}, image ${env.IMAGE_REPOSITORY}:${env.IMAGE_TAG}, GitOps update ${env.GITOPS_COMMIT_CREATED == 'true' ? 'pushed' : 'not required'}."
            }
        }
    }

    post {
        always {
            script {
                echo "Pipeline result: ${currentBuild.currentResult}; source commit: ${env.APP_COMMIT_SHA ?: 'unknown'}; image tag: ${env.IMAGE_TAG ?: 'not built'}; GitOps commit: ${env.GITOPS_COMMIT_CREATED}."
            }
        }
        unsuccessful {
            archiveArtifacts(
                artifacts: 'target/habit-tracker.jar,target/surefire-reports/*.xml,target/site/jacoco/**',
                allowEmptyArchive: true,
                fingerprint: true
            )
        }
        cleanup {
            cleanWs(deleteDirs: true, notFailBuild: true)
        }
    }
}
