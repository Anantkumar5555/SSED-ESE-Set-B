# Online Food Ordering System — Kubernetes Deployment & Monitoring (ESE Set B / AI316B)

## 1. Project Overview

This repository contains the complete containerization, Kubernetes deployment, Prometheus monitoring, Grafana dashboarding, and latency alerting implementation for the **Online Food Ordering System (Campus Eats)** as part of the **DevOps End-Semester Practical Examination (AI316B — Set B)**.

The application is a three-tier full-stack web system consisting of an Angular 18 frontend served by Nginx, a Java 17 Spring Boot 3.3.5 REST API instrumented with Spring Boot Actuator and Micrometer Prometheus, and a MySQL 8.0 database backed by persistent Kubernetes storage.

---

## 2. Aim and Objectives

**Aim:** To containerize the full-stack Online Food Ordering System using multi-stage Docker builds, deploy it on Kubernetes with persistent storage and health probes, and monitor API performance using Prometheus and Grafana with latency alerting.

**Objectives:**
- Containerize the Angular frontend and Spring Boot backend using optimized multi-stage Dockerfiles.
- Deploy MySQL, backend, and frontend into a dedicated `food-ordering` Kubernetes namespace with ConfigMap, Secret, PersistentVolumeClaim, ClusterIP/NodePort Services, Ingress, resource limits, and liveness/readiness probes.
- Verify application functionality across `/api/menu`, `/api/orders`, `/health`, `/actuator/health`, and `/actuator/prometheus`.
- Configure Prometheus to scrape the Spring Boot backend via Kubernetes Service DNS and `kube-state-metrics` for pod readiness metrics.
- Execute and interpret PromQL queries for request rate, 95th percentile (p95) latency, and 5xx error rate.
- Build and export a 4-panel Grafana dashboard (`Food Ordering Application Performance`) and configure a latency alert rule (`High Backend API Latency`).

---

## 3. Technologies Used

| Layer | Technology / Tool | Version / Details |
|---|---|---|
| Frontend | Angular + Nginx | Angular 18.2 (`@angular-devkit/build-angular`), `nginx:1.27-alpine` |
| Backend | Java Spring Boot | Java 17, Spring Boot 3.3.5, Maven 3.9.9, Actuator + Micrometer |
| Database | MySQL | `mysql:8.0` (`spring-boot-starter-jdbc`, `mysql-connector-j`) |
| Containerization | Docker & Docker Compose | Multi-stage Dockerfiles (`node:20-alpine`, `eclipse-temurin:17-jre-alpine`) |
| Orchestration | Kubernetes | Docker Desktop Kubernetes (`v1.36.1`, `desktop-control-plane`) |
| Monitoring | Prometheus + kube-state-metrics | `prom/prometheus:v2.55.1`, `kube-state-metrics:v2.13.0` |
| Visualization & Alerting | Grafana | `grafana/grafana:11.3.0` (Unified Alerting) |

---

## 4. System Architecture

```text
User / Browser
   │
   ▼  (NodePort 30080 / port-forward 127.0.0.1:30080)
[Frontend Pod: Nginx + Angular 18]  (food-ordering namespace)
   │  /api/*, /actuator/*, /health -> proxy_pass http://backend:8080
   ▼  (ClusterIP Service: backend:8080)
[Backend Pod: Spring Boot 3.3.5 + Actuator/Micrometer]
   │  JDBC -> mysql.food-ordering.svc.cluster.local:3306
   ▼  (ClusterIP Service: mysql:3306)
[MySQL 8.0 Pod] ──► [PVC: mysql-pvc (1Gi, standard StorageClass)]

Monitoring Namespace (monitoring)
[Prometheus:9090] ──► scrapes backend.food-ordering.svc.cluster.local:8080/actuator/prometheus
                  ──► scrapes kube-state-metrics.monitoring.svc.cluster.local:8080/metrics
[Grafana:3000]    ──► queries http://prometheus.monitoring.svc.cluster.local:9090
```

### Repository Structure

- `frontend/Dockerfile`, `frontend/nginx.conf`, `frontend/src/main.ts` — Angular UI and Nginx reverse proxy.
- `backend/Dockerfile`, `backend/pom.xml`, `backend/src/main/java/edu/lab/food/MenuController.java`, `backend/src/main/resources/application.properties` — REST API, MySQL JDBC order persistence (`demo_orders`), and Prometheus histogram metrics.
- `docker-compose.yml` — Local multi-container verification stack (`food-mysql`, `food-backend`, `food-frontend`).
- `k8s/00-namespace.yaml` to `k8s/07-ingress.yaml` — Kubernetes manifests for `food-ordering`.
- `k8s/monitoring/00-namespace.yaml` to `03-grafana.yaml` — Kubernetes manifests for `monitoring` (Prometheus, `kube-state-metrics`, Grafana).
- `prometheus/prometheus.yml` — Prometheus scrape configuration.
- `prometheus/grafana/food-ordering-dashboard.json` — Exported Grafana dashboard JSON.
- `prometheus/grafana/alert-rule.json` — Grafana latency alert rule definition.
- `screenshots/` — Captured verification evidence.

---

## 5. Docker Containerization Instructions

### Build and Tag Images

```powershell
# Frontend multi-stage build (Angular production bundle -> Nginx)
docker build -t food-ordering-frontend:1.0.0 -t food-ordering-frontend:latest ./frontend

# Backend multi-stage build (Maven package -> Temurin 17 JRE Alpine)
docker build -t food-ordering-backend:1.0.0 -t food-ordering-backend:latest ./backend

# Verify built images
docker images
```

### Run & Verify Locally with Docker Compose

```powershell
docker compose up -d
docker ps --filter "name=food-"
```

Test endpoints locally:
- Frontend UI: `http://localhost:4200/`
- Backend Health: `http://localhost:8080/health`
- Menu API: `http://localhost:8080/api/menu`

Stop compose stack before Kubernetes testing:
```powershell
docker compose down
```

### Push to Docker Hub (Optional / Registry Submission)

```powershell
docker login
docker tag food-ordering-frontend:1.0.0 <dockerhub-username>/food-ordering-frontend:1.0.0
docker tag food-ordering-backend:1.0.1 <dockerhub-username>/food-ordering-backend:1.0.1
docker push <dockerhub-username>/food-ordering-frontend:1.0.0
docker push <dockerhub-username>/food-ordering-backend:1.0.1
```

---

## 6. Kubernetes Deployment Instructions

Apply all application manifests in `food-ordering`:

```powershell
kubectl apply -f ./k8s/
```

Verify resources:

```powershell
kubectl get namespaces
kubectl get pods -n food-ordering -o wide
kubectl get deployments -n food-ordering
kubectl get svc -n food-ordering
kubectl get pvc -n food-ordering
kubectl get configmaps -n food-ordering
kubectl get secrets -n food-ordering
kubectl describe pods -n food-ordering
```

### Deploy Monitoring Stack (`monitoring` Namespace)

```powershell
kubectl apply -f ./k8s/monitoring/
kubectl get pods,svc -n monitoring
```

### Expose Services Locally via `kubectl port-forward`

```powershell
kubectl port-forward -n food-ordering svc/frontend 30080:80 --address 127.0.0.1
kubectl port-forward -n food-ordering svc/backend 18080:8080 --address 127.0.0.1
kubectl port-forward -n monitoring svc/prometheus 9090:9090 --address 127.0.0.1
kubectl port-forward -n monitoring svc/grafana 30300:3000 --address 127.0.0.1
```

---

## 7. Prometheus Configuration & PromQL Queries

`prometheus/prometheus.yml` scrapes the backend via Kubernetes Service DNS (`backend.food-ordering.svc.cluster.local:8080/actuator/prometheus`) every `15s`, along with `kube-state-metrics.monitoring.svc.cluster.local:8080/metrics` and `localhost:9090`.

In `backend/src/main/resources/application.properties`, histogram buckets are enabled via:
```properties
management.metrics.distribution.percentiles-histogram.http.server.requests=true
```

### PromQL Queries & Explanations

1. **HTTP Request Rate**
   ```promql
   sum(rate(http_server_requests_seconds_count[5m]))
   ```
   Calculates the total number of HTTP requests per second handled by the Spring Boot backend averaged over a rolling 5-minute window across all endpoints and status codes.

2. **95th Percentile (p95) HTTP Response Latency**
   ```promql
   histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket[5m])))
   ```
   Aggregates request duration histogram buckets (`le`) over 5 minutes and computes the 95th percentile response latency in seconds—meaning 95% of requests completed faster than this value.

3. **HTTP 5xx Error Rate**
   ```promql
   sum(rate(http_server_requests_seconds_count{status=~"5.."}[5m]))
   ```
   *(Dashboard query uses `or vector(0)` so zero-error periods render cleanly as `0 req/s`.)*  
   Measures the rate of HTTP 5xx server errors per second over a 5-minute window to detect backend failures.

4. **Backend Pod Readiness (Grafana Panel 4)**
   ```promql
   sum(kube_pod_status_ready{namespace="food-ordering",pod=~"backend-.*",condition="true"})
   ```
   Uses `kube-state-metrics` to report the count of Ready backend pods in `food-ordering`.

---

## 8. Grafana Dashboard & Alert Configuration

### Dashboard
- **Name:** `Food Ordering Application Performance`
- **Exported File:** `prometheus/grafana/food-ordering-dashboard.json`
- **Panels:**
  1. **HTTP Request Rate Over Time** (`timeseries`, unit: `reqps`)
  2. **95th Percentile HTTP Response Latency** (`timeseries`, unit: `s`)
  3. **HTTP 5xx Response Rate** (`timeseries`, unit: `reqps`)
  4. **Backend Pod Availability / Readiness** (`stat`, `Ready (1)`)

### Alert Rule
- **Rule Name:** `High Backend API Latency` (saved in `prometheus/grafana/alert-rule.json`)
- **Evaluation Interval:** `1m` | **Pending Period (`for`):** `2m`
- **Condition (`C`):** `($A > 1) && ($B > 0.05)`
  - `$A`: `histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket[5m])))` (> `1` second)
  - `$B`: `sum(rate(http_server_requests_seconds_count[5m]))` (> `0.05` req/s minimum traffic protection to prevent false alerts on idle traffic)
- **Labels:** `severity=warning`, `service=food-ordering-backend`
- **Controlled Latency Test:** Triggered via `/api/simulate-latency?delayMs=1800`, pushing p95 latency to `~2.11s` and transitioning the alert from `Normal` -> `Pending` -> `Firing`, then returning to `Normal` once traffic normalized.

---

## 9. Testing Instructions & Actual URLs

| Service / Endpoint | Local URL (via `port-forward`) |
|---|---|
| Frontend Homepage & Menu | `http://127.0.0.1:30080/` |
| Menu API (via Frontend proxy / Backend) | `http://127.0.0.1:30080/api/menu` / `http://127.0.0.1:18080/api/menu` |
| Orders API (`GET` / `POST`) | `http://127.0.0.1:30080/api/orders` |
| Backend Health (`{"status":"ok"}`) | `http://127.0.0.1:18080/health` |
| Actuator Health (includes MySQL `db: UP`) | `http://127.0.0.1:18080/actuator/health` |
| Prometheus Metrics | `http://127.0.0.1:18080/actuator/prometheus` |
| Prometheus UI & Targets | `http://127.0.0.1:9090/` and `http://127.0.0.1:9090/targets` |
| Grafana UI | `http://127.0.0.1:30300/` (`admin` / `admin`) |
| Grafana Dashboard | `http://127.0.0.1:30300/d/food-ordering-perf/food-ordering-application-performance` |

```powershell
# Health and API verification
Invoke-RestMethod http://127.0.0.1:18080/health
Invoke-RestMethod http://127.0.0.1:18080/actuator/health
Invoke-RestMethod http://127.0.0.1:30080/api/menu
Invoke-RestMethod -Method Post -Uri http://127.0.0.1:30080/api/orders -ContentType "application/json" -Body '{"items":[{"id":1,"name":"Margherita Pizza","price":249}]}'
Invoke-RestMethod http://127.0.0.1:30080/api/orders
```

---

## 10. Troubleshooting

- **Docker Compose port `3306` conflict:** Host MySQL was already bound to `3306`; `docker-compose.yml` maps `3307:3306` while containers still communicate over `mysql:3306` internally.
- **Port `8080` / `3000` already in use on localhost:** `kubectl port-forward` uses `18080:8080` for backend and `30300:3000` for Grafana.
- **`http_server_requests_seconds_bucket` missing in Prometheus:** Fixed by setting `management.metrics.distribution.percentiles-histogram.http.server.requests=true` in `backend/src/main/resources/application.properties`.
- **Docker Desktop Kind-based node image cache:** When updating local images without a remote push, bump the image tag (e.g., `1.0.0` -> `1.0.1`) so `kubelet` loads the new image instead of reusing the cached `1.0.0` layer.

---

## 11. Results and Conclusion

All three application pods (`frontend`, `backend`, `mysql`) and all three monitoring pods (`prometheus`, `kube-state-metrics`, `grafana`) ran cleanly in `Running` (`1/1 Ready`) state with `mysql-pvc` (`1Gi`) `Bound`. The Angular frontend successfully loaded the menu and submitted demo orders persisted in MySQL. Prometheus scraped all targets (`UP`), evaluated all three PromQL queries with real traffic, and Grafana visualized the 4-panel dashboard and verified the `High Backend API Latency` alert rule transitioning through `Pending` and `Firing` under controlled latency testing.
