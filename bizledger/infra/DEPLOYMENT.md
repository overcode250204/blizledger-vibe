# BizLedger deployment

The base `docker-compose.yml` runs local infrastructure. Select an application overlay to run the Spring services, .NET notification service and Gateway.

## Local development

1. Copy `infra/.env.example` to `infra/.env` and replace every placeholder. Generate the RSA JWT key pair as described in `docs/SECRET_ROTATION.md`; put the PKCS#8 private value in the local environment file for Identity and configure the public-key JSON ring for all verifiers. Use independent values for the remaining secrets.
2. From `infra/`, validate and start the development stack:

   ```powershell
   docker compose --env-file .env -f docker-compose.yml -f docker-compose.dev.yml config
   docker compose --env-file .env -f docker-compose.yml -f docker-compose.dev.yml up --build -d
   docker compose --env-file .env -f docker-compose.yml -f docker-compose.dev.yml ps
   ```

3. Start the existing frontend from `bizledger-ui/` with `npm run dev`; its API client targets the Gateway at `http://localhost:8080`.
4. Stop containers without deleting persistent state:

   ```powershell
   docker compose --env-file .env -f docker-compose.yml -f docker-compose.dev.yml down
   ```

The development overlay builds images from the backend workspace root. Each Java Dockerfile installs `common` before packaging its service. It includes Reporting Service on container port 8087, projecting `order.events` and `payment.events` into `reporting_db`. Only the Gateway is published for application traffic; Config Server and Eureka bind to loopback for local inspection. Infrastructure ports remain published by the development base file.

## Production application deployment

The production Compose file deploys application images onto an existing Docker network. PostgreSQL, MongoDB, Redis, Kafka, Elasticsearch and Zipkin must already be provisioned, reachable on that network, and configured with the hostnames and credentials in the production environment file. The external network must exist before deployment.

1. Copy `infra/.env.prod.example` to an untracked `infra/.env.prod`.
2. Replace every placeholder, set real external service endpoints, and use published `image@sha256:<digest>` references for every application image.
3. Create the external network and validate the Compose model:

   ```powershell
   docker network create bizledger-prod
   docker compose --env-file .env.prod -f docker-compose.prod.yml config
   ```

4. Deploy after the external services and images are ready:

   ```powershell
   docker compose --env-file .env.prod -f docker-compose.prod.yml up -d
   docker compose --env-file .env.prod -f docker-compose.prod.yml ps
   ```

The production file publishes no application container ports. Attach the HTTPS ingress or reverse proxy to the external network and route application traffic to `api-gateway-service:8080`. The application containers run read-only, non-root, with dropped Linux capabilities. Cookie security is enabled, demo seeding is disabled, and payment sandbox mode is disabled.

The checked-in production env file contains invalid example image digests and placeholder credentials. Replace them before deployment. Image publishing, external infrastructure provisioning, TLS ingress setup, database migration execution and live stack validation remain deployment-environment tasks; Compose parsing alone does not verify them.
