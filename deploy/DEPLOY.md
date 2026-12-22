# API

The BulkGo API is a Java 17 Spring Boot service. Cloud Run builds it from this repository. Nothing here uses containers you build yourself.

## Local

```
cp .env.example .env
# Fill the secret values in .env.
set -a && source .env && set +a
mvn -q -DskipTests package
java -jar target/bulk-order-api-0.1.0.jar
```

The process listens on port 8080. Flyway applies `db/migration` on startup. Creating a tenant applies `db/tenant` to that tenant's schema.

## Cloud Run

1. Create a Cloud SQL for PostgreSQL instance and an empty database.
2. Copy `.env.production` and replace every `REPLACE_` value. That file stays on your machine.
3. Set the Cloud Run service environment from `.env.production`.
4. Attach the Cloud SQL instance to the service and grant the runtime service account `Cloud SQL Client`.
5. Deploy from this directory:

```
gcloud run deploy bulkgo-api \
  --source . \
  --project bulkbot-517615 \
  --region asia-south1 \
  --allow-unauthenticated
```

Cloud Run sets `PORT`. The service must use `SPRING_PROFILES_ACTIVE=prod`. Startup fails if a production secret is missing, still a local value, or still points at localhost.

The frontend calls this API from the server. After the service has an HTTPS URL, set the Firebase `BFF_URL` to that URL.

## What to watch

`/actuator/health` on this process. The production profile exposes health only.
