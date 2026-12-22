# API

The BulkGo API is a Java 17 Spring Boot service. Cloud Run builds it from the GitHub repository `zilicstech/bulkgo-api`. The deploy is started from the Google Cloud console, not from this machine.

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
2. Open `.env.production` on this machine and replace every `REPLACE_` value. Do not commit that file.
3. In the Google Cloud console, open Cloud Run and connect the GitHub repository `zilicstech/bulkgo-api`.
4. Set the branch to `main`, the build context to `/`, and the build type to Google Cloud buildpacks.
5. Set the service environment from `.env.production`.
6. Attach the Cloud SQL instance and grant the runtime service account `Cloud SQL Client`.
7. Allow unauthenticated invocations. The API checks its own sign-in token.

Cloud Run sets `PORT`. The service must use `SPRING_PROFILES_ACTIVE=prod`. Startup fails if a production secret is missing, still a local value, or still points at localhost. `project.toml` keeps the build on Java 17.

The frontend calls this API from the server. After the service has an HTTPS URL, set the Firebase `BFF_URL` to that URL.

## What to watch

`/actuator/health` on this process. The production profile exposes health only.
