# Habit Tracker

A self-contained Spring Boot REST API + dashboard for tracking daily/weekly habits and streaks.
**No external database** — all data is held in memory (`ConcurrentHashMap`) for the life of the process.

## Tech stack
- Java 25 (LTS)
- Spring Boot 3.5.16 (`spring-boot-starter-web`, `spring-boot-starter-validation`)
- Maven (packaged as an executable jar)
- Vanilla HTML/CSS/JS dashboard (served as a static resource, no frontend build step)

## Requirements
- **JDK 25+** installed and set as `JAVA_HOME` (verify with `java -version`)
- Maven 3.9+ (verify with `mvn -version`)
- Confirm `mvn -version` reports Java 25; Maven uses `JAVA_HOME`, which may differ from the `java` on your `PATH`.

## Build

```bash
mvn clean package
```

This produces `target/habit-tracker.jar`.

## Run

```bash
java -jar target/habit-tracker.jar
```

Then open **http://localhost:8080** in your browser for the dashboard, or call the API directly.

## REST API

| Method | Endpoint                        | Description                          |
|--------|----------------------------------|---------------------------------------|
| GET    | `/api/habits`                    | List all habits                      |
| GET    | `/api/habits/{id}`               | Get a single habit                   |
| POST   | `/api/habits`                    | Create a habit                       |
| PUT    | `/api/habits/{id}`               | Update a habit's name/description    |
| DELETE | `/api/habits/{id}`               | Delete a habit                       |
| PATCH  | `/api/habits/{id}/active`        | Activate/deactivate a habit          |
| POST   | `/api/habits/{id}/complete`      | Mark habit complete for today (or `?date=YYYY-MM-DD`) |
| DELETE | `/api/habits/{id}/complete`      | Unmark completion for a date         |
| GET    | `/api/habits/{id}/stats`         | Streaks + last-7-day completion rate |

### Example: create a habit

```bash
curl -X POST http://localhost:8080/api/habits \
  -H "Content-Type: application/json" \
  -d '{"name":"Drink water","description":"8 glasses a day","frequency":"DAILY"}'
```

### Example: mark it done today

```bash
curl -X POST http://localhost:8080/api/habits/1/complete
```

## SonarQube code scan

### Requirements
- A running SonarQube server (Community Edition is fine) — locally via Docker is easiest, or use SonarCloud
- Java 25+ (same JDK used to build the project)
- Maven 3.9+
- A Sonar authentication token (generate from the SonarQube UI: **My Account → Security → Generate Token**)
- Network access from your machine to the SonarQube server (default port `9000`)

### 1. Start a local SonarQube server (skip if you already have one, or are using SonarCloud)
```bash
docker run -d --name sonarqube -p 9000:9000 sonarqube:community
```
Wait ~1 minute, then open http://localhost:9000 (default login `admin` / `admin`, it'll prompt you to change the password). Generate a token as noted above.

### 2. Run the scan via Maven (recommended — no separate scanner install needed)
```bash
mvn clean verify sonar:sonar \
  -Dsonar.host.url=http://localhost:9000 \
  -Dsonar.token=YOUR_GENERATED_TOKEN
```
- `clean verify` compiles, runs tests, and generates the JaCoCo coverage report the `pom.xml` is already configured to produce.
- `sonar:sonar` (from the `sonar-maven-plugin` already added to `pom.xml`) runs the actual analysis and uploads results to the server.

### 3. Alternative: standalone `sonar-scanner` CLI
If you'd rather not use the Maven plugin, install the [SonarScanner CLI](https://docs.sonarsource.com/sonarqube/latest/analyzing-source-code/scanners/sonarscanner/), then from the project root:
```bash
mvn clean verify        # still needed, to produce target/classes + jacoco.xml
sonar-scanner -Dsonar.token=YOUR_GENERATED_TOKEN
```
This picks up settings from `sonar-project.properties`, already included in the project.

### 4. Using SonarCloud instead of a local server
Replace `-Dsonar.host.url` with SonarCloud's URL and add your organization key:
```bash
mvn clean verify sonar:sonar \
  -Dsonar.host.url=https://sonarcloud.io \
  -Dsonar.organization=YOUR_ORG_KEY \
  -Dsonar.token=YOUR_SONARCLOUD_TOKEN
```

### Where results show up
After the scan finishes, open the SonarQube/SonarCloud dashboard for project key `habit-tracker` to see bugs, code smells, vulnerabilities, and test coverage (from JaCoCo).

## Notes
- Streaks (`currentStreak`, `longestStreak`) are recalculated automatically whenever a habit is marked/unmarked complete.
- Because storage is in-memory, restarting the app clears all data. Swapping in a real database later just means replacing `HabitRepository` with a Spring Data JPA repository — the service/controller layers don't need to change.

## Container build and run

```bash
docker build -t habit-tracker:local .
docker run --rm -p 8080:8080 -e PORT=8080 habit-tracker:local
```

Health endpoints:

- `http://localhost:8080/actuator/health`
- `http://localhost:8080/actuator/health/liveness`
- `http://localhost:8080/actuator/health/readiness`

## Kubernetes

Build or publish the image with the name configured in `kubernetes/deployment.yaml`, then apply the manifests:

```bash
kubectl apply -f kubernetes/deployment.yaml
kubectl apply -f kubernetes/service.yaml
kubectl get pods,service
```

The deployment uses one replica because habit data is stored in memory. Persistence must be added before horizontal scaling.

## Jenkins CI/CD

The root `Jenkinsfile` builds and tests this application, sends analysis to
SonarQube, waits for the Quality Gate before building or pushing an image, and
then updates only `image.repository` and `image.tag` in a separate GitOps
repository. Argo CD, not Jenkins, deploys the resulting GitOps commit. The
pipeline does not run `kubectl` or Helm install/upgrade commands.

### Jenkins prerequisites

- Configure Jenkins tools named `jdk25` and `maven3`. **This project targets
  Java 25 in `pom.xml`; Java 21 will not compile it.** The JDK used by the
  Jenkins agent must be Java 25.
- Configure the SonarQube server as `SonarQube`, with its token stored in
  Jenkins credentials. Install the SonarQube Scanner for Jenkins plugin and
  configure the server webhook to
  `https://<jenkins-url>/sonarqube-webhook/` so `waitForQualityGate` can resume.
- Install the Git, SSH Agent, Pipeline Maven Integration, and Workspace Cleanup
  plugins. The job must have read access to this application repository.
- Use a Linux build agent with Bash, Docker CLI and daemon access, AWS CLI,
  Helm, and Mike Farah `yq` v4 available on `PATH`.
- Prefer an IAM role on the Jenkins agent for ECR access. It needs permission to
  describe/list and pull from the `my-java-app` repository, obtain an ECR
  authorization token, and upload image layers/manifests. Create the ECR
  repository in `ap-south-1` first and set image tag mutability to `IMMUTABLE`;
  the pipeline fails closed if tags are mutable.
- Create the Jenkins SSH private-key credential ID `gitops-ssh` with write
  access to the GitOps repository. Configure the agent's SSH `known_hosts`;
  do not put credentials in the repository URL.
- Configure the job to load this `Jenkinsfile`. At build time set the
  `GITOPS_REPO_URL` parameter to the GitOps repository's SSH URL. The default
  chart path is `apps/my-java-app`; change the `GITOPS_CHART_PATH` parameter if
  the actual repository uses another path. The chart must have
  `values.yaml` keys `image.repository` and `image.tag`; the pipeline checks
  these paths and verifies the rendered Deployment image before committing.
- The current Argo CD Application manifest in this application repository points
  at this repository's `my-java-app` chart directory. If Jenkins updates a
  separate GitOps repository, configure Argo CD to watch that repository and
  its chart path as well; this pipeline does not change or apply the Argo CD
  Application.
- The default Git commit identity is `Jenkins CI <jenkins@localhost>`. If your
  Git hosting policy requires a verified identity, update
  `GITOPS_COMMIT_AUTHOR_NAME` and `GITOPS_COMMIT_AUTHOR_EMAIL` in the Jenkinsfile.

The pipeline uses the full 40-character application commit as the image tag and
records the Jenkins build number as an OCI image label. If that immutable ECR
tag already exists, the pipeline verifies its source-revision label and avoids
a duplicate push. It also skips the GitOps commit when the values already match.
