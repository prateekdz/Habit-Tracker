# Professional CI/CD Audit Report

## Application profile

- Framework: Spring Boot 3.5.16
- Language/runtime: Java 25 (LTS)
- Build tool: Maven
- Artifact: `target/habit-tracker.jar`
- Start command: `java -jar target/habit-tracker.jar`
- Default port: `8080` (override with `PORT`)
- Health endpoints: `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness`
- UI: static dashboard at `/`
- REST API: `/api/habits`
- Database: none; state is held in an in-memory `ConcurrentHashMap`
- Runtime external dependencies: none; the JVM and Maven dependencies only

## Existing assets

- Maven build and JaCoCo plugin were already configured.
- SonarQube Maven settings were already present.
- One Spring context smoke test existed.
- No Docker, Kubernetes, CI, environment-file, or Maven Wrapper configuration existed.

## Audit findings

1. Maven was not installed or available on the validation host `PATH`, although Maven 3.9.9 is compatible with the project.
2. The application has no persistence and will lose all habit data on restart or pod replacement.
3. Multiple replicas would create split-brain in-memory state; Kubernetes is configured with one replica.
4. The public CORS configuration remains unchanged because no trusted production origins are defined by the project.
5. Generic server exceptions previously exposed exception messages. The handler now logs the full exception and returns a generic client response.
6. There are no secrets or credential files referenced by the project.

## Added production configurations

- Spring Boot Actuator health endpoints for container probes.
- Configurable `PORT` environment variable.
- Multi-stage Docker build using Maven 3.9.11 and Java 25.
- Non-root container user and read-only-root-capable Kubernetes security context.
- Kubernetes Deployment and ClusterIP Service.
- GitHub Actions Maven verify and Docker build job.
- Focused API and streak tests.
- GitHub Actions, Docker build/runtime, Maven compiler, and project documentation target Java 25.

## Audit-time validation (before the Java 25 upgrade)

- Maven 3.9.9 with Java 21.0.13: `clean verify` passed before the upgrade.
- Tests: 6 run, 0 failures, 0 errors, 0 skipped.
- JaCoCo report: instruction coverage 364/712 (51.1%), line coverage 103/187 (55.1%), branch coverage 19/32 (59.4%).
- Executable JAR: `target/habit-tracker.jar`.
- Runtime smoke test on port `18080`: application started successfully.
- `/actuator/health`: HTTP 200, status `UP`.
- `/api/habits`: HTTP 200.
- `/`: HTTP 200.

## Remaining issues

- Docker Desktop was installed but its Linux engine daemon was not running, so the Docker image could not be built locally.
- The generated Maven Wrapper could not be installed through Windows PowerShell due a local distribution-cache move failure; Maven 3.9.9 validation used a temporary binary instead.
- The application is intentionally stateful only in process memory. It has no persistent database and Kubernetes must remain at one replica until persistence is introduced.
- No SonarQube server or token was available locally, so the Sonar upload was not executed.
