<div align="center">

# Habit Tracker

### Build streaks. Ship with confidence.

A small habit-tracking application and an engineering exercise in Java 25,
container security, CI quality gates, immutable artifacts, and GitOps delivery
to Kubernetes.

[![CI](https://github.com/prateekdz/Habit-Tracker/actions/workflows/ci.yml/badge.svg)](https://github.com/prateekdz/Habit-Tracker/actions/workflows/ci.yml)
![Java 25](https://img.shields.io/badge/Java-25%20LTS-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2.1-6DB33F?logo=springboot&logoColor=white)
![Maven](https://img.shields.io/badge/Maven-3.9.9-C71A36?logo=apachemaven&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-multi--stage-2496ED?logo=docker&logoColor=white)
![Kubernetes](https://img.shields.io/badge/Kubernetes-EKS-326CE5?logo=kubernetes&logoColor=white)
![Helm](https://img.shields.io/badge/Helm-chart-0F1689?logo=helm&logoColor=white)
![Jenkins](https://img.shields.io/badge/Jenkins-CI-D24939?logo=jenkins&logoColor=white)
![Argo CD](https://img.shields.io/badge/Argo%20CD-GitOps-EF7B4D?logo=argo&logoColor=white)

[Repository](https://github.com/prateekdz/Habit-Tracker) ·
[Live demo (last observed)](http://habit-app-alb-110350027.ap-south-1.elb.amazonaws.com/)

**Project status: release not deployed** — Java 25 verification and GitHub
Actions CI #7 passed, and account-scoped persistence and Cognito OIDC
authentication are implemented locally. The deployed ECR image and Argo CD
release have not been replaced or revalidated with these changes.

</div>

<p align="center">
  <img src="execution-screenshots/live-demo-current-2026-12-31.png"
       alt="Habit Tracker browser dashboard captured from the live demo"
       width="900">
</p>
<p align="center"><sub>Genuine live-demo capture from 2026-12-31. It shows the previously deployed application, not a new release.</sub></p>

> [!WARNING]
> The current public deployment is an older, unauthenticated HTTP release.
> The locally updated source requires PostgreSQL and Cognito configuration;
> it is not yet deployed. Do not enter sensitive data into the public demo.

## Project overview

Habit Tracker lets signed-in users create daily or weekly habits, record
completions, and review streaks and recent completion rates. Spring Boot
serves both the REST API and browser dashboard. The current source persists
habits and shared login sessions in PostgreSQL, scopes records to the Cognito
OIDC subject, and uses Flyway for schema migration.

The delivery workflow demonstrates a Java build and test stage, JaCoCo
coverage, SonarQube analysis and a Quality Gate, container build and scanning,
Amazon ECR publishing, and GitOps reconciliation through Argo CD and Helm.
The repository configuration is implemented, but the current production
release is not security-approved or fully verified.

## Architecture

```mermaid
flowchart LR
  GH["GitHub: main branch"] --> J["Jenkins release pipeline"]
  GH -.->|push / pull request verification| GA["GitHub Actions"]

  subgraph CI["Continuous integration and image release"]
    J --> MV["Java 25 / Maven"]
    MV --> T["JUnit, Spring context and MockMvc API tests"]
    T --> JC["JaCoCo XML coverage"]
    JC --> SQ["SonarQube analysis"]
    SQ --> QG{"Quality Gate"}
    QG -->|pass| DB["Docker build and container smoke test"]
    DB --> TV["Trivy HIGH / CRITICAL gate"]
    TV --> EP["Push immutable commit-SHA image to ECR"]
    EP --> ES["ECR scan and HIGH / CRITICAL gate"]
    ES --> GV["Commit image digest to Helm production values"]
  end

  GA --> GAV["Maven verification, optional Sonar analysis, Docker build"]
  GV --> AC["Argo CD automated sync"]
  AC --> HC["Helm chart"]
  HC --> EK["Kubernetes on EKS"]
  EK --> SVC["ClusterIP Service"]
  SVC --> APP["Authenticated Habit Tracker on port 8080"]
  APP --> OIDC["Amazon Cognito OIDC"]
  APP --> DB["PostgreSQL + Flyway"]
```

Jenkins and Argo CD use the **same GitHub repository**: Jenkins updates
`my-java-app/values-production.yaml`, and Argo CD watches `main` and the
`my-java-app/` chart path. This is not a separate GitOps repository. Jenkins
does not run `kubectl` or `helm upgrade`; Argo CD reconciles the committed
desired state.

## Technology

| Area | Implementation |
| --- | --- |
| Backend | Java 25 LTS, Spring Boot 4.2.1 |
| API and validation | Spring MVC, Jakarta Bean Validation, Actuator |
| Identity and sessions | Spring Security OAuth 2.0 / OIDC, Cognito, JDBC-backed Spring Session |
| Persistence | Spring Data JPA, PostgreSQL, Flyway |
| Build and tests | Maven 3.9.9, Spring Boot Test, MockMvc |
| Coverage and code quality | JaCoCo, SonarQube |
| Container | Multi-stage Docker build, Eclipse Temurin 25 |
| Container security | Trivy HIGH/CRITICAL gate; Amazon ECR basic scan |
| CI | Jenkins Declarative Pipeline; GitHub Actions |
| Registry | Amazon ECR, `ap-south-1` |
| Packaging and delivery | Helm, Argo CD |
| Runtime | Kubernetes / Amazon EKS |
| Monitoring | Actuator health probes and Kubernetes Metrics Server |

There is no Prometheus or Grafana configuration in this repository.

## Application capabilities

- Create, list, retrieve, update, activate/deactivate, and delete habits.
- Record or undo a completion for today or a supplied ISO-8601 date.
- Track total completions, current streak, longest streak, and the
  last-seven-days completion rate.
- Choose `DAILY` or `WEEKLY` as a habit frequency.
- Authenticate through Cognito OIDC and isolate habits by the authenticated subject.
- Persist habits and shared sessions in PostgreSQL.
- Use a responsive browser UI served from `src/main/resources/static/`.
- Check liveness and readiness using Spring Boot Actuator.

### REST API

Base path: `/api/habits`. All habit endpoints require authentication; browser
mutations require a CSRF token, available from `GET /api/csrf`.

| Method | Endpoint | Purpose |
| --- | --- | --- |
| `GET` | `/api/habits` | List habits |
| `POST` | `/api/habits` | Create a habit |
| `GET` | `/api/habits/{id}` | Retrieve a habit |
| `PUT` | `/api/habits/{id}` | Update a habit |
| `DELETE` | `/api/habits/{id}` | Delete a habit |
| `PATCH` | `/api/habits/{id}/active` | Change active state |
| `POST` | `/api/habits/{id}/complete` | Record a completion |
| `DELETE` | `/api/habits/{id}/complete` | Undo a completion |
| `GET` | `/api/habits/{id}/stats` | Read streak and completion statistics |
| `GET` | `/api/csrf` | Return a CSRF token for the authenticated browser session |

Completion endpoints accept an optional `date=YYYY-MM-DD`; when omitted, the
application uses the current date. Habit names are required and limited to
100 characters; descriptions are limited to 500 characters.

API examples require a valid authenticated session and, for state changes, a
valid CSRF token. The browser client handles the CSRF exchange automatically.

## Repository layout

```text
.
├── .github/workflows/ci.yml        # GitHub Actions verification workflow
├── .mvn/wrapper/                   # Maven Wrapper configuration
├── .dockerignore
├── argocd/
│   └── my-java-app-application.yaml # Argo CD source and destination
├── execution-screenshots/          # Captured UI and tool evidence
├── kubernetes/                     # Standalone reference Deployment and Service
├── my-java-app/
│   ├── templates/                  # Helm Deployment, Service, probes, etc.
│   ├── Chart.yaml
│   ├── values.yaml                 # Chart defaults
│   └── values-production.yaml      # Argo CD production overrides
├── src/main/java/                  # API, OIDC security, JPA model and services
├── src/main/resources/
│   ├── application.properties      # PostgreSQL, session and Cognito settings
│   ├── db/migration/               # Flyway schema migrations
│   └── static/                     # Browser dashboard and CSRF-aware client
├── src/test/java/                  # Persistence, API, security and context tests
├── Dockerfile                      # Multi-stage image build
├── Jenkinsfile                     # CI, image publication and GitOps update
├── mvnw / mvnw.cmd                 # Unix and Windows Maven Wrapper launchers
├── pom.xml                         # Java, dependencies, JaCoCo and Sonar config
└── sonar-project.properties        # Standalone Sonar scanner configuration
```

The Argo CD Application uses the Helm chart, not the standalone
`kubernetes/` reference manifests.

## CI pipeline

### GitHub Actions

`.github/workflows/ci.yml` runs on pushes and pull requests. It sets up
Temurin 25, runs Maven `clean verify`, optionally runs SonarQube analysis when
both Sonar secrets are set, and builds the Docker image. This workflow does
not contain a SonarQube Quality Gate wait or publish to ECR.

### Jenkins release pipeline

The root `Jenkinsfile` is configured to:

1. Check out the source and permit release work only from `main`.
2. Validate Java 25 and required agent tools.
3. Clean, compile, test, generate JaCoCo XML, and package the JAR.
4. Run SonarQube analysis and abort unless its Quality Gate passes.
5. Build the `linux/amd64` image, validate its non-root user and healthcheck,
   and smoke-test the API and Actuator endpoint.
6. Run a digest-pinned Trivy image scan and block HIGH or CRITICAL findings.
7. Push an immutable full-commit-SHA image tag to ECR.
8. Wait for the ECR scan and block HIGH or CRITICAL findings.
9. Read the Argo CD source path and production values file from
   `argocd/my-java-app-application.yaml`; update only that values file with
   the image repository and immutable digest.
10. Lint and render the Helm chart, verify the rendered image digest, then
    commit and push the GitOps change.
11. Wait for Argo CD to report `Synced` / `Healthy`, then verify the live
    Deployment digest, completed rollout, ready replica count, and Service
    endpoints using read-only Kubernetes commands.

Jenkins skips its own GitOps-only commits by author and commit message to
avoid a pipeline loop. Jenkins does not apply Kubernetes resources with
`kubectl` or `helm`; Argo CD alone reconciles the GitOps commit. The post-sync
verification stage requires an AWS identity able to update kubeconfig and
read the EKS cluster, plus `kubectl` on the Jenkins agent.

The pipeline expects Jenkins tools named `jdk25` and `maven3`, a SonarQube
installation named `SonarQube`, a configured Quality Gate webhook, Docker
Buildx, AWS CLI access to ECR, Helm, Mike Farah `yq` v4, `curl`, and the
`kubectl` CLI and AWS EKS read access. It also expects the Jenkins credential
`gitops-github-token`. Secrets belong in Jenkins
Credentials or GitHub Actions Secrets, never in source or Helm values.

## GitOps and Kubernetes

The Argo CD Application is configured for:

- Repository: `https://github.com/prateekdz/Habit-Tracker.git`
- Branch: `main`
- Chart path: `my-java-app/`
- Values file: `values-production.yaml`
- Namespace: `my-java-app`
- Sync policy: automated, with pruning and self-healing enabled

The chart renders the image as `repository@sha256:digest` when a digest is
set. The checked-out production values define one replica, a ClusterIP
Service, and disabled Ingress and autoscaling. The updated source uses shared
PostgreSQL persistence, but production database and session configuration
must exist before deploying or scaling it. Kubernetes probes use Actuator
liveness/readiness endpoints, and the container runs as UID/GID `10001` with
a read-only root filesystem and dropped capabilities.
Secrets are referenced only by name from pre-created Kubernetes Secrets; the
chart does not create or populate secret values.

### Validate and inspect

These checks do not change the cluster:

```bash
helm lint ./my-java-app --values ./my-java-app/values-production.yaml
helm template my-java-app ./my-java-app \
  --values ./my-java-app/values-production.yaml

argocd app get my-java-app
argocd app wait my-java-app --sync --health

kubectl get deployments,pods,services,endpoints -n my-java-app
kubectl rollout status deployment/my-java-app-my-java-app -n my-java-app
kubectl logs deployment/my-java-app-my-java-app -n my-java-app --all-pods=true --tail=100
kubectl get events -n my-java-app --sort-by=.metadata.creationTimestamp
kubectl top pods -n my-java-app
```

For a local health check through the Service, use a separate terminal:

```bash
kubectl port-forward -n my-java-app service/my-java-app-my-java-app 8080:80
curl --fail http://localhost:8080/actuator/health
```

For releases, update the watched Git configuration and let Argo CD reconcile
it. Do not deploy with `kubectl apply` or `helm upgrade`.

## Run locally

Prerequisites: JDK 25, Maven 3.9.9 or later, PostgreSQL, and a Cognito OIDC
application with a hosted login domain and callback URL
`https://<application-hostname>/login/oauth2/code/cognito`. Configure
`SPRING_DATASOURCE_URL`,
`SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `COGNITO_REGION`,
`COGNITO_USER_POOL_ID`, `COGNITO_CLIENT_ID`, and `COGNITO_CLIENT_SECRET`.
Set `SESSION_COOKIE_SECURE=false` only for local HTTP development; keep it
enabled behind production HTTPS.

### Windows PowerShell

The direct Maven command is the supported local path in this Windows
workspace; `mvnw.cmd` has failed during its cache-directory move.

```powershell
git clone https://github.com/prateekdz/Habit-Tracker.git
Set-Location Habit-Tracker
java -version
mvn -version
mvn -B clean verify
$env:SPRING_DATASOURCE_URL = "jdbc:postgresql://localhost:5432/habit_tracker"
$env:SPRING_DATASOURCE_USERNAME = "habit_tracker"
$env:SPRING_DATASOURCE_PASSWORD = "<local database password>"
$env:COGNITO_REGION = "<AWS region>"
$env:COGNITO_USER_POOL_ID = "<Cognito user-pool ID>"
$env:COGNITO_CLIENT_ID = "<Cognito app-client ID>"
$env:COGNITO_CLIENT_SECRET = "<Cognito app-client secret>"
$env:SESSION_COOKIE_SECURE = "false"
mvn spring-boot:run
```

### Linux / macOS

The wrapper launcher is executable in the CI fix commit. `mvnw.cmd` still
fails during cache-directory setup on this Windows host; the CI workflow uses
the configured Maven installation rather than relying on that script.

```bash
git clone https://github.com/prateekdz/Habit-Tracker.git
cd Habit-Tracker
java -version
./mvnw -B -ntp clean verify
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/habit_tracker
export SPRING_DATASOURCE_USERNAME=habit_tracker
export SPRING_DATASOURCE_PASSWORD='<local database password>'
export COGNITO_REGION='<AWS region>'
export COGNITO_USER_POOL_ID='<Cognito user-pool ID>'
export COGNITO_CLIENT_ID='<Cognito app-client ID>'
export COGNITO_CLIENT_SECRET='<Cognito app-client secret>'
export SESSION_COOKIE_SECURE=false
./mvnw spring-boot:run
```

Open <http://localhost:8080/> for the dashboard. Set `PORT` to use another
port. Never use placeholder values for database or Cognito credentials.

## Docker

The multi-stage `Dockerfile` builds the JAR with Maven and runs it on a
digest-pinned Temurin 25 JRE base. The runtime image installs its healthcheck
tool, uses a non-root account, and listens on port `8080`.

```bash
docker build -t habit-tracker:local .
docker run --rm -p 8080:8080 \
  -e SPRING_DATASOURCE_URL \
  -e SPRING_DATASOURCE_USERNAME \
  -e SPRING_DATASOURCE_PASSWORD \
  -e COGNITO_REGION \
  -e COGNITO_USER_POOL_ID \
  -e COGNITO_CLIENT_ID \
  -e COGNITO_CLIENT_SECRET \
  -e SESSION_COOKIE_SECURE=false \
  habit-tracker:local
curl --fail http://localhost:8080/actuator/health
```

The Jenkins pipeline tags release images with the full source commit SHA and
records the ECR digest in `values-production.yaml`; production references the
digest rather than a mutable tag.

## Quality, security and validation

### Commands

```bash
mvn -B test
mvn -B clean verify
```

Surefire test reports are written under `target/surefire-reports/`. JaCoCo
generates HTML and XML reports under `target/site/jacoco/`; SonarQube reads
the XML report. Java 25 `clean verify` currently passes 20 JUnit tests
covering service behavior, Flyway/JPA startup, MockMvc API behavior, CSRF
enforcement, and account isolation. H2 is test-only; runtime uses PostgreSQL.

For an optional local SonarQube scan, set `SONAR_HOST_URL` and `SONAR_TOKEN`
in the environment. Do not commit the token:

```bash
mvn -B clean verify sonar:sonar \
  -Dsonar.host.url="$SONAR_HOST_URL" \
  -Dsonar.token="$SONAR_TOKEN"
```

GitHub Actions requires `SONAR_HOST_URL` and `SONAR_TOKEN` to be both set or
both absent. When configured, the workflow runs analysis but does not enforce
the Quality Gate; Jenkins does.

### Verification snapshot — 2026-12-31

| Check | Observed result |
| --- | --- |
| Maven | Java 25 `clean verify` passed in an isolated copy on 2026-12-31 against H2 and PostgreSQL 17.12: 20 tests, 0 failures/errors/skips; JaCoCo: 91.7% instruction, 73.5% branch, 91.0% line coverage |
| Helm | `helm lint` and production `helm template` rendering passed during this README review; lint reports only the optional chart-icon recommendation |
| GitHub Actions | CI #8 failed because Linux could not execute `./mvnw` (`Permission denied`); the wrapper is now tracked executable (`100755`), and CI #9 [passed](https://github.com/prateekdz/Habit-Tracker/actions/runs/52987930000) on the current main commit |
| Jenkins | The live Jenkins Declarative Pipeline linter accepted the updated Jenkinsfile; an updated release build has not been verified |
| SonarQube | A saved Quality Gate screenshot shows `Passed`; no new analysis of the current worktree was verified |
| Local container | Final candidate `habit-tracker:release-candidate-20261231` built and smoke-tested: health `UP`, API/CSRF HTTP 401, browser login redirect HTTP 302, UID 10001. Local Trivy: 0 critical/high, 37 medium, 5 low. It is not an ECR release |
| Live application | Last checked healthy over HTTP; current deployment still used the previous image |

`helm lint` reports only the optional chart-icon recommendation. CI #9 verified
the current main commit. It did not run Sonar, Jenkins, ECR publication, or a
Kubernetes deployment. CI #7 was an earlier successful run on the wrapper-fix
branch; it predates the current application changes.

### Image findings and release gate

The latest scan of the existing ECR image tag
`d8d906e044deeb498f6dccdf8f85ad95f1013749` reported **5 critical, 46 high,
27 medium, and 2 low** findings. The currently observed live image digest is
`sha256:7e5e732e7bd2e2258d11dd88140200b588629b846fb3d3d48bb3ff3c5deb3187`.
No new candidate image has been published to ECR. The final local image
`habit-tracker:release-candidate-20261231` was scanned by Trivy on 2026-12-31:
**0 critical, 0 high, 37 medium, and 5 low** (Ubuntu 24.04 base; no Java
artifact findings). The local Docker image ID is
`sha256:344e2c8928ab1dec052d68a312cb6a975987dcdae88e8156779b0836e1919524`.
This is local evidence only, not an ECR scan or deployment approval.

Jenkins blocks publication before GitOps update when Trivy finds HIGH or
CRITICAL issues, and it blocks the GitOps update if ECR reports HIGH or
CRITICAL findings. Medium/low findings are not suppressed by the pipeline.

## Evidence gallery

These are genuine saved screenshots. They document the named interface at
capture time and do not prove that the currently checked-out source or a new
image is deployed.

<table>
  <tr>
    <td colspan="2" align="center">
      <a href="execution-screenshots/github-actions-ci-9-passed-2026-12-31.png">
        <img src="execution-screenshots/github-actions-ci-9-passed-2026-12-31.png"
             alt="GitHub Actions CI run 9 succeeded on main"
             width="800">
      </a><br>
      <strong>GitHub Actions CI #9</strong><br>
      Genuine capture of the successful verification run on the current main
      commit. CI #8's wrapper permission failure is resolved.
    </td>
  </tr>
  <tr>
    <td colspan="2" align="center">
      <a href="execution-screenshots/github-actions-ci-7-passed-2026-12-31.png">
        <img src="execution-screenshots/github-actions-ci-7-passed-2026-12-31.png"
             alt="GitHub Actions CI run 7 succeeded on the wrapper-fix branch"
             width="800">
      </a><br>
      <strong>GitHub Actions CI #7</strong><br>
      User-provided capture from 2026-12-31. This run predates the current
      application changes and did not run SonarQube or deploy.
    </td>
  </tr>
  <tr>
    <td align="center">
      <a href="execution-screenshots/live-demo-current-2026-12-31.png">
        <img src="execution-screenshots/live-demo-current-2026-12-31.png"
             alt="Habit Tracker live dashboard" width="420">
      </a><br>
      <strong>Application</strong><br>
      Live demo capture, 2026-12-31
    </td>
    <td align="center">
      <a href="execution-screenshots/sonarqube-quality-gate-passed.png">
        <img src="execution-screenshots/sonarqube-quality-gate-passed.png"
             alt="SonarQube project dashboard showing a passed Quality Gate"
             width="420">
      </a><br>
      <strong>SonarQube</strong><br>
      Historical Quality Gate capture
    </td>
  </tr>
  <tr>
    <td align="center">
      <a href="execution-screenshots/argocd-application-status-redacted.png">
        <img src="execution-screenshots/argocd-application-status-redacted.png"
             alt="Redacted Argo CD application status" width="420">
      </a><br>
      <strong>Argo CD</strong><br>
      Sync and health status at capture time
    </td>
    <td align="center">
      <a href="execution-screenshots/sonarqube-habit-tracker-overview.png">
        <img src="execution-screenshots/sonarqube-habit-tracker-overview.png"
             alt="SonarQube Habit Tracker overview" width="420">
      </a><br>
      <strong>Code quality overview</strong><br>
      Historical SonarQube capture
    </td>
  </tr>
</table>

Current Jenkins execution, a new ECR scan, Kubernetes rollout, rollback, and
current pod/metrics screenshots are pending. The saved Jenkins screenshot
contains a public management address, so it is not embedded here. The Docker
Desktop screenshot is local image inventory only, not proof of a registry
push.

## Project status and limitations

**The checked-out changes are not yet a production release.** The status
below separates local source validation from the older image still running
in EKS.

### Implemented in the repository

- Java 25 / Spring Boot REST API and browser dashboard.
- Cognito OIDC authentication, CSRF protection, and per-account habit isolation.
- PostgreSQL-backed habits and JDBC-backed shared sessions, managed by Flyway.
- JaCoCo XML/HTML reporting and SonarQube configuration.
- Multi-stage non-root Docker image with healthcheck.
- Helm chart with probes, resource settings, optional autoscaling, and
  external Secret references.
- Argo CD Application with automated sync, pruning, and self-heal.
- Jenkins stages for quality gates, container scans, immutable ECR publishing,
  and digest-based GitOps updates.

### Verified locally or from external systems

- Java 25 `mvn clean verify` passed 20 tests in an isolated copy of the current
  worktree against H2 and PostgreSQL 17.12; Flyway migrations and Hibernate
  validation completed. JaCoCo reported 91.7% instruction, 73.5% branch, and
  91.0% line coverage.
- The final local Docker candidate passed health, unauthenticated API/CSRF, and
  browser-login smoke checks and runs as UID/GID 10001. Local Trivy reported
  zero critical/high findings; this candidate was not pushed to ECR.
- GitHub Actions CI #7 passed on the wrapper-fix branch before the current
  application changes; Sonar was skipped because the required credentials were
  absent.
- The current Jenkinsfile passed the live Jenkins Declarative Pipeline linter;
  this validates syntax, not a pipeline execution.
- Helm lint and production template rendering passed during this README review.
- Argo CD last reported `Synced` / `Healthy` at revision `f198092...`.
- The existing application's health endpoint last returned HTTP 200 / `UP`;
  this was the old unauthenticated release, not the current source.

### Blocked or not yet verified for this release

- The updated Jenkins pipeline has not completed a build; its credentials,
  SonarQube Quality Gate, Trivy/ECR scans, publication, and GitOps push remain
  unverified.
- The existing ECR image has known critical/high findings. No replacement
  digest has been published or deployed.
- Production PostgreSQL endpoint and Secret references, Cognito pool/client
  configuration, application hostname, and TLS certificate are not available.
- Existing habit entries are held in the old process memory and are not
  migrated automatically by the new schema.
- The EKS API allowlist was restricted to the approved `152.59.233.169/32`;
  Jenkins management ingress has not been restricted.
- Argo CD and Kubernetes have not synchronized or rolled out this source.
- Windows `mvnw.cmd` still fails during cache-directory setup; installed Maven
  is the current local Windows path.

## Next steps

1. Provide the PostgreSQL, Cognito, hostname, and TLS configuration required
   for the secured application.
2. Confirm whether transient records in the existing in-memory release may be
   discarded at cutover.
3. Verify the updated Jenkins pipeline, configured credentials, Quality Gate,
   Trivy/ECR scans, image digest, and GitOps update.
4. Add post-sync rollout verification and validate Argo CD, Kubernetes health,
   rollback, and metrics against the new digest.

## Author

**Prateek Dwivedi**

- [GitHub](https://github.com/prateekdz)
- [LinkedIn](https://www.linkedin.com/in/prateekdz/)
