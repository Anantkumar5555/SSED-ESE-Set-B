# DEVOPS END-SEMESTER PRACTICAL REPORT (AI316B — SET B)

---

## 1. Experiment Title

**Containerization, Kubernetes Deployment, Prometheus Monitoring, Grafana Visualization, and Latency Alerting of a Full-Stack Online Food Ordering System**

---

## 2. Aim

To design and implement an end-to-end containerized deployment and observability pipeline for a three-tier Online Food Ordering System (Angular frontend, Java Spring Boot backend, and MySQL database) on Kubernetes, integrated with Prometheus metrics collection, `kube-state-metrics`, a four-panel Grafana performance dashboard, and a threshold-based Grafana latency alert rule.

---

## 3. Objectives

1. Containerize the Angular 18 frontend and Java 17 Spring Boot backend using optimized multi-stage Dockerfiles and verify local execution via Docker Compose.
2. Deploy the full-stack application into a dedicated Kubernetes namespace (`food-ordering`) using ConfigMaps, Secrets, PersistentVolumeClaims (PVC), Deployments, ClusterIP/NodePort Services, Ingress, CPU/memory limits, and HTTP liveness/readiness probes.
3. Validate end-to-end application connectivity across the Nginx reverse proxy, Spring Boot REST endpoints (`/api/menu`, `/api/orders`, `/health`, `/actuator/health`), and MySQL persistence (`demo_orders` table).
4. Expose Micrometer Prometheus histogram metrics at `/actuator/prometheus` and configure Prometheus to scrape the backend Kubernetes Service and `kube-state-metrics`.
5. Execute and interpret PromQL queries for HTTP request rate, 95th percentile (p95) latency, and HTTP 5xx error rate.
6. Build and export the `Food Ordering Application Performance` Grafana dashboard with four panels and verify the `High Backend API Latency` alert rule under controlled latency testing.

---

## 4. Theory

- **Multi-Stage Docker Builds:** Separate compile-time SDK dependencies (`node:20-alpine` for Angular CLI, `maven:3.9.9-eclipse-temurin-17` for Java compilation) from minimal runtime images (`nginx:1.27-alpine` and `eclipse-temurin:17-jre-alpine`), reducing final image size and attack surface.
- **Kubernetes Orchestration:** Provides declarative lifecycle management via Deployments, internal service discovery via CoreDNS (`mysql.food-ordering.svc.cluster.local`, `backend.food-ordering.svc.cluster.local`), externalized configuration via ConfigMaps and Secrets, persistent storage via PersistentVolumeClaims (`ReadWriteOnce`), and self-healing via liveness and readiness probes.
- **Prometheus & Micrometer:** Spring Boot Actuator with `micrometer-registry-prometheus` exports time-series counters and latency histogram buckets (`http_server_requests_seconds_bucket`) at `/actuator/prometheus`. Prometheus periodically pulls these metrics over HTTP and stores them in a Time Series Database (TSDB) queryable via PromQL.
- **Grafana & Unified Alerting:** Grafana connects to Prometheus as a data source to visualize real-time time-series and status panels, and evaluates PromQL alert conditions with a configurable evaluation interval, pending duration (`for`), and minimum traffic guard to prevent false positives during idle periods.

---

## 5. Tools and Technologies

- **Frontend:** Angular 18.2 (`@angular-devkit/build-angular:application`), Nginx `1.27-alpine`
- **Backend:** Java 17, Spring Boot `3.3.5`, Maven `3.9.9`, Spring Boot Actuator, Micrometer Prometheus Registry, Spring JDBC
- **Database:** MySQL `8.0` (`mysql-connector-j`)
- **Container Engine & Compose:** Docker `29.9.3`, Docker Compose `v5.7.0`
- **Kubernetes Cluster:** Docker Desktop Kubernetes `v1.36.1` (`desktop-control-plane`), `kubectl v1.36.1`
- **Monitoring & Alerting:** Prometheus `v2.55.1`, `kube-state-metrics v2.13.0`, Grafana `11.3.0`

---

## 6. System Architecture

The system is partitioned into two Kubernetes namespaces:

1. **`food-ordering` Namespace (Application Tier):**
   - **Frontend (`frontend` Deployment + `NodePort 30080` Service):** Serves compiled Angular static files on port `80` and reverse-proxies `/api/`, `/actuator/`, and `/health` to `http://backend:8080`.
   - **Backend (`backend` Deployment + `ClusterIP 8080` Service):** Exposes REST endpoints and Actuator metrics on port `8080`, connects to MySQL via `SPRING_DATASOURCE_URL` (`jdbc:mysql://mysql.food-ordering.svc.cluster.local:3306/food`), and defines `/health` liveness/readiness probes.
   - **Database (`mysql` Deployment + `ClusterIP 3306` Service + `mysql-pvc` 1Gi PVC):** Persists relational data in `/var/lib/mysql` backed by the `standard` (`rancher.io/local-path`) StorageClass.

2. **`monitoring` Namespace (Observability Tier):**
   - **Prometheus (`NodePort 30090`):** Scrapes `backend.food-ordering.svc.cluster.local:8080/actuator/prometheus`, `kube-state-metrics.monitoring.svc.cluster.local:8080/metrics`, and itself every `15s`.
   - **`kube-state-metrics` (`ClusterIP 8080`):** Exposes Kubernetes pod readiness metrics (`kube_pod_status_ready`) via RBAC `ClusterRole`.
   - **Grafana (`NodePort 30300`):** Provisioned with Prometheus as default data source, hosts the 4-panel performance dashboard, and evaluates the latency alert rule.

---

## 7. Implementation

### Step 1: Docker Containerization (Q1 — Part A)
- Created `frontend/Dockerfile` using `node:20-alpine` to build `dist/food-ui/browser` and `nginx:1.27-alpine` with `frontend/nginx.conf` to serve the SPA and proxy API/Actuator traffic.
- Created `backend/Dockerfile` using `maven:3.9.9-eclipse-temurin-17` to build `food-api-1.0.0.jar` and `eclipse-temurin:17-jre-alpine` running under non-root user `appuser`.
- Updated `backend/src/main/resources/application.properties` to enable `management.metrics.distribution.percentiles-histogram.http.server.requests=true` and `management.endpoint.health.show-details=always`.
- Updated `backend/src/main/java/edu/lab/food/MenuController.java` to persist demo orders into MySQL (`demo_orders` table), add `GET /api/orders`, and expose `/api/simulate-latency` for controlled alert verification.
- Populated `docker-compose.yml` and verified multi-container health locally.

![Frontend Docker Build](screenshots/01-docker-frontend-build.png)
*Figure 1: Multi-stage Docker build of the Angular frontend (`screenshots/01-docker-frontend-build.png`).*

![Backend Docker Build](screenshots/02-docker-backend-build.png)
*Figure 2: Multi-stage Docker build of the Spring Boot backend (`screenshots/02-docker-backend-build.png`).*

![Docker Images](screenshots/03-docker-images.png)
*Figure 3: Verified Docker images (`screenshots/03-docker-images.png`).*

![Docker Running Containers](screenshots/04-docker-containers.png)
*Figure 4: Local verification of running Docker Compose containers (`screenshots/04-docker-containers.png`).*

---

### Step 2: Kubernetes Deployment (Q1 — Part B)
Created and applied manifests in `k8s/`:
- `00-namespace.yaml`: `food-ordering` namespace.
- `01-configmap.yaml`: `food-config` containing `DB_HOST` (`mysql.food-ordering.svc.cluster.local`), `DB_PORT`, `DB_NAME`, `SERVER_PORT`, and `SPRING_DATASOURCE_URL`.
- `02-secret.yaml`: `food-secret` storing MySQL credentials (`Opaque` Secret).
- `03-database-pvc.yaml`: `mysql-pvc` requesting `1Gi` (`ReadWriteOnce`).
- `04-database.yaml`: `mysql` Deployment (`mysql:8.0`) with PVC mount and `mysqladmin ping` probes, plus `ClusterIP` Service `mysql:3306`.
- `05-backend.yaml`: `backend` Deployment (`food-ordering-backend:1.0.1`) with CPU/memory requests (`200m`/`256Mi`) and limits (`500m`/`512Mi`), `/health` liveness & readiness probes, and `ClusterIP` Service `backend:8080`.
- `06-frontend.yaml`: `frontend` Deployment (`food-ordering-frontend:1.0.0`) with resource requests/limits and `NodePort` Service `frontend` (`80:30080/TCP`).
- `07-ingress.yaml`: `food-ordering-ingress` routing `/` and `/api`.

![Kubernetes Namespaces](screenshots/05-kubernetes-namespace.png)
*Figure 5: Kubernetes namespaces showing `food-ordering` and `monitoring` Active (`screenshots/05-kubernetes-namespace.png`).*

![Kubernetes Pods](screenshots/06-kubernetes-pods.png)
*Figure 6: All application pods in `food-ordering` Running and Ready `1/1` (`screenshots/06-kubernetes-pods.png`).*

![Kubernetes Deployments](screenshots/07-kubernetes-deployments.png)
*Figure 7: Kubernetes Deployments (`screenshots/07-kubernetes-deployments.png`).*

![Kubernetes Services](screenshots/08-kubernetes-services.png)
*Figure 8: Kubernetes Services (`screenshots/08-kubernetes-services.png`).*

![Kubernetes PVC](screenshots/09-kubernetes-pvc.png)
*Figure 9: Bound MySQL PersistentVolumeClaim (`screenshots/09-kubernetes-pvc.png`).*

![Kubernetes ConfigMap and Secret](screenshots/10-kubernetes-configmap-secret.png)
*Figure 10: ConfigMap and Secret metadata in `food-ordering` (`screenshots/10-kubernetes-configmap-secret.png`).*

---

### Step 3: Application Verification
Accessed the application via `kubectl port-forward` (`http://127.0.0.1:30080/` and `http://127.0.0.1:18080/`):
- Confirmed homepage and menu items (`Margherita Pizza` ₹249, `Veg Burger` ₹129, `Pasta Alfredo` ₹199) loaded via `/api/menu`.
- Submitted a demo order via UI and verified `Demo order received — FOOD-...` plus persistence in MySQL via `GET /api/orders`.
- Confirmed `/health` (`{"status":"ok"}`) and `/actuator/health` (`"status":"UP"`, `"db":{"status":"UP","details":{"database":"MySQL"}}`).

![Frontend Homepage](screenshots/11-frontend-homepage.png)
*Figure 11: Campus Eats Angular frontend homepage (`screenshots/11-frontend-homepage.png`).*

![Food Menu](screenshots/12-food-menu.png)
*Figure 12: Food menu rendered from backend `/api/menu` (`screenshots/12-food-menu.png`).*

![Successful Demo Order](screenshots/13-demo-order.png)
*Figure 13: Demo order confirmation message (`screenshots/13-demo-order.png`).*

![Backend Health Endpoint](screenshots/14-backend-health.png)
*Figure 14: Backend `/actuator/health` showing MySQL `UP` (`screenshots/14-backend-health.png`).*

---

### Step 4: Prometheus Monitoring (Q2 — Part A)
- Deployed Prometheus, `kube-state-metrics`, and Grafana manifests from `k8s/monitoring/`.
- Verified `prometheus/prometheus.yml` scrapes `http://backend.food-ordering.svc.cluster.local:8080/actuator/prometheus`.
- Verified all three targets (`food-ordering-spring`, `kube-state-metrics`, `prometheus`) report `UP`.
- Executed all three PromQL queries under active application traffic.

![Prometheus Interface](screenshots/15-prometheus-interface.png)
*Figure 15: Prometheus web interface (`screenshots/15-prometheus-interface.png`).*

![Prometheus Targets](screenshots/16-prometheus-targets.png)
*Figure 16: Prometheus Targets page showing all targets `UP` (`screenshots/16-prometheus-targets.png`).*

![PromQL Request Rate](screenshots/17-prometheus-request-rate.png)
*Figure 17: PromQL Query 1 — HTTP request rate graph (`screenshots/17-prometheus-request-rate.png`).*

![PromQL Latency](screenshots/18-prometheus-latency.png)
*Figure 18: PromQL Query 2 — 95th percentile HTTP response latency graph (`screenshots/18-prometheus-latency.png`).*

![PromQL Error Rate](screenshots/19-prometheus-errors.png)
*Figure 19: PromQL Query 3 — HTTP 5xx error rate graph (`screenshots/19-prometheus-errors.png`).*

---

### Step 5: Grafana Dashboard & Alerting (Q2 — Parts B & C)
- Verified provisioned Prometheus data source (`http://prometheus.monitoring.svc.cluster.local:9090`).
- Created dashboard **Food Ordering Application Performance** (`prometheus/grafana/food-ordering-dashboard.json`) with four panels:
  1. HTTP Request Rate Over Time
  2. 95th Percentile HTTP Response Latency
  3. HTTP 5xx Response Rate
  4. Backend Pod Availability / Readiness (`Ready (1)`)
- Configured Grafana alert rule **High Backend API Latency** (`prometheus/grafana/alert-rule.json`):
  - Evaluation interval: `1m`, Pending period (`for`): `2m`.
  - Condition: `($A > 1) && ($B > 0.05)` combining p95 latency > `1s` with minimum traffic > `0.05 req/s`.
  - Labels: `severity=warning`, `service=food-ordering-backend`.
- Executed controlled latency traffic via `/api/simulate-latency?delayMs=1800`, elevating p95 latency to `~2.11s` and transitioning the alert state from `Normal` -> `Pending` -> `Firing`, then returning to `Normal`.

![Grafana Interface](screenshots/20-grafana-interface.png)
*Figure 20: Grafana web interface (`screenshots/20-grafana-interface.png`).*

![Grafana Data Source](screenshots/21-grafana-datasource.png)
*Figure 21: Provisioned Prometheus data source in Grafana (`screenshots/21-grafana-datasource.png`).*

![Grafana Dashboard](screenshots/22-grafana-dashboard.png)
*Figure 22: Complete 4-panel Food Ordering Application Performance dashboard (`screenshots/22-grafana-dashboard.png`).*

![Grafana Alert Config](screenshots/23-grafana-alert-config.png)
*Figure 23: High Backend API Latency rule configuration and active Firing evaluation (`screenshots/23-grafana-alert-config.png`).*

![Grafana Alert Evaluation Status](screenshots/24-grafana-alert-status.png)
*Figure 24: Grafana Alert Rules evaluation status view (`screenshots/24-grafana-alert-status.png`).*

---

## 8. Commands Summary

```powershell
# 1. Build Docker images
docker build -t food-ordering-frontend:1.0.0 -t food-ordering-frontend:latest ./frontend
docker build -t food-ordering-backend:1.0.0 -t food-ordering-backend:latest ./backend
docker images

# 2. Deploy Kubernetes application & monitoring stacks
kubectl apply -f ./k8s/
kubectl apply -f ./k8s/monitoring/

# 3. Verify Kubernetes resources
kubectl get namespaces
kubectl get pods,deployments,svc,pvc,configmaps,secrets -n food-ordering
kubectl get pods,svc -n monitoring

# 4. Port-forward services locally
kubectl port-forward -n food-ordering svc/frontend 30080:80 --address 127.0.0.1
kubectl port-forward -n food-ordering svc/backend 18080:8080 --address 127.0.0.1
kubectl port-forward -n monitoring svc/prometheus 9090:9090 --address 127.0.0.1
kubectl port-forward -n monitoring svc/grafana 30300:3000 --address 127.0.0.1
```

---

## 9. Observations

1. Without `management.metrics.distribution.percentiles-histogram.http.server.requests=true`, Spring Boot Actuator exports `_count`, `_sum`, and `_max` but omits `_bucket` series required by `histogram_quantile()`. Enabling this property resolved p95 latency calculation.
2. When there are zero HTTP 5xx responses, `sum(rate(http_server_requests_seconds_count{status=~"5.."}[5m]))` returns an empty vector in Prometheus; appending `or vector(0)` in Grafana ensures a continuous `0 req/s` baseline.
3. Minimum traffic protection (`$B > 0.05`) prevented false latency alerts during idle periods while accurately firing after 2 consecutive minutes when p95 latency rose to `~2.11s` under controlled load (`~0.59–0.77 req/s`).
4. `mysql-pvc` dynamically bound via `rancher.io/local-path` (`WaitForFirstConsumer`) as soon as the `mysql` pod was scheduled.

---

## 10. Results

- **Docker Containerization:** `food-ordering-frontend:1.0.0` (73.9 MB) and `food-ordering-backend:1.0.0` / `1.0.1` (373 MB) built and passed multi-container verification.
- **Kubernetes Deployment:** All pods (`frontend`, `backend`, `mysql`, `prometheus`, `kube-state-metrics`, `grafana`) reached `1/1 Running`, `mysql-pvc` reached `Bound`, and all probes succeeded.
- **Application Testing:** Menu retrieval (`/api/menu`), demo order submission & MySQL persistence (`/api/orders`), and health checks (`/health`, `/actuator/health`) passed.
- **Monitoring & Alerting:** All 3 Prometheus targets reported `UP`, all 3 PromQL queries returned verified data, the 4-panel Grafana dashboard rendered live metrics, and `High Backend API Latency` transitioned cleanly through `Pending` to `Firing` and back to `Normal`.

---

## 11. Conclusion

The Online Food Ordering System was successfully containerized, deployed on Kubernetes with persistent storage and health probes, and instrumented for full-stack observability. By combining Spring Boot Actuator, Micrometer histograms, `kube-state-metrics`, Prometheus, and Grafana Unified Alerting, both application-level SLOs (request rate, p95 latency, 5xx errors) and infrastructure-level pod readiness were continuously monitored and verified under real and controlled test workloads.
