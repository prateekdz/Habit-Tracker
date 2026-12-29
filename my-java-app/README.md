# my-java-app Helm chart

This chart packages the existing Habit Tracker Spring Boot application. It uses
the application's configured container port (`PORT`, default `8080`) and its
Actuator liveness/readiness endpoints. It does not create or print Kubernetes
Secret data.

## Install

```sh
helm upgrade --install habit-tracker ./my-java-app \
  --namespace habit-tracker --create-namespace \
  -f ./my-java-app/values-production.yaml
```

Before installing, ensure the cluster can pull the configured image. For EKS
managed node groups, grant ECR read access to the node IAM role. If using an
existing Kubernetes Secret, create it separately in the target namespace and
add only its name to `existingSecrets`.

## Configuration reference

| Setting | Purpose |
| --- | --- |
| `nameOverride`, `fullnameOverride` | Override generated Kubernetes resource names. |
| `replicaCount` | Fixed Deployment replicas when autoscaling is disabled; defaults to two. |
| `revisionHistoryLimit` | Number of old ReplicaSets retained by the Deployment. |
| `terminationGracePeriodSeconds` | Shutdown grace period; the app uses Spring graceful shutdown. |
| `image.repository` | Container registry/repository. |
| `image.digest` | Immutable image digest. Used when `image.tag` is empty. |
| `image.tag` | Version tag; takes precedence when non-empty. Prefer a unique registry-enforced immutable tag. If both are empty, `Chart.appVersion` is used. |
| `image.pullPolicy` | Kubernetes image pull policy. |
| `image.pullSecrets[].name` | Existing image-pull Secret names in the release namespace. |
| `containerPort` | App container port and the `PORT` environment value. The service targets the named `http` port. |
| `configMap.enabled` | Create and import the non-sensitive application ConfigMap. |
| `configMap.data` | Non-sensitive environment variables imported from the ConfigMap. Do not put credentials here. |
| `existingSecrets[].name`, `existingSecrets[].optional` | Reference an existing Secret and optionally allow it to be absent; all keys are imported as environment variables. No Secret resources or values are generated. |
| `extraEnv` | Additional non-sensitive container environment entries. Use `existingSecrets` for sensitive values. |
| `serviceAccount.create` | Create a dedicated ServiceAccount. |
| `serviceAccount.name` | Override the generated ServiceAccount name; when creation is disabled, defaults to `default`. |
| `serviceAccount.annotations` | Annotations for workload identity integrations, if configured separately. |
| `serviceAccount.automountServiceAccountToken` | Kubernetes API token mount; disabled by default. Enable only if required. |
| `service.type` | Service type; defaults to `ClusterIP`. |
| `service.port`, `service.targetPort` | Service-facing port and target port/name. |
| `service.labels`, `service.annotations` | Additional Service metadata. |
| `ingress.enabled` | Create an Ingress when an Ingress controller is installed. |
| `ingress.className` | IngressClass to handle the resource. |
| `ingress.annotations` | Controller-specific Ingress annotations. |
| `ingress.hosts[].host`, `ingress.hosts[].paths[].path`, `ingress.hosts[].paths[].pathType` | Host and path rules routed to this Service. When enabled, provide at least one host with paths. |
| `ingress.tls[].hosts`, `ingress.tls[].secretName` | TLS hostnames and existing Secret reference; this chart does not create TLS Secrets. |
| `autoscaling.enabled` | Create an `autoscaling/v2` HPA and omit fixed Deployment replicas. |
| `autoscaling.minReplicas`, `autoscaling.maxReplicas` | HPA replica bounds. |
| `autoscaling.targetCPUUtilizationPercentage` | Average CPU utilization target; requires resource requests and a metrics API. |
| `autoscaling.targetMemoryUtilizationPercentage` | Optional memory utilization target; `null` disables this metric. |
| `resources.requests.cpu`, `resources.requests.memory`, `resources.limits.cpu`, `resources.limits.memory` | Container CPU and memory scheduling requests and limits. CPU HPA utilization uses the CPU request as its baseline. |
| `startupProbe.enabled`, `.path`, `.periodSeconds`, `.timeoutSeconds`, `.failureThreshold` | Configure the startup HTTP probe. Defaults use `/actuator/health/liveness`; the named `http` container port is used. |
| `readinessProbe.enabled`, `.path`, `.periodSeconds`, `.timeoutSeconds`, `.failureThreshold`, `.successThreshold` | Configure when the Pod receives Service traffic. Defaults use `/actuator/health/readiness`. |
| `livenessProbe.enabled`, `.path`, `.periodSeconds`, `.timeoutSeconds`, `.failureThreshold` | Configure process health checks. Defaults use `/actuator/health/liveness`. |
| `strategy.type`, `strategy.rollingUpdate.maxSurge`, `.maxUnavailable` | Deployment update strategy; defaults use rolling updates with no unavailable replicas. |
| `podSecurityContext.runAsNonRoot`, `.runAsUser`, `.runAsGroup`, `.fsGroup`, `.seccompProfile` | Pod-level non-root identity, shared file group, and syscall filter. |
| `containerSecurityContext.allowPrivilegeEscalation`, `.readOnlyRootFilesystem`, `.runAsNonRoot`, `.runAsUser`, `.runAsGroup`, `.capabilities.drop` | Container hardening settings; defaults run as UID/GID 10001 with a read-only root filesystem and no Linux capabilities. |
| `tmp.enabled`, `tmp.sizeLimit` | Writable, size-limited `/tmp` volume for the read-only container filesystem. |
| `commonLabels` | Additional labels shared by resources; standard selector labels are protected. |
| `deploymentAnnotations` | Additional Deployment annotations. |
| `podLabels`, `podAnnotations` | Additional Pod template labels/annotations. |
| `nodeSelector`, `tolerations`, `affinity` | Pod scheduling constraints. |

When `configMap.enabled` is true, changing its data updates the Pod template
checksum and triggers a rollout. Do not override the standard `app.kubernetes.io/name`
or `app.kubernetes.io/instance` labels in `podLabels`.

The HPA requires a functioning metrics API (for example, metrics-server). Ingress
requires an installed controller and, for HTTPS, a pre-created TLS Secret. The
application stores habit data in memory; Kubernetes replicas do not share that
data and restarts lose it.
