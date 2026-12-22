# API

The BulkGo API is a Java 17 Spring Boot service. Cloud Run builds the `Dockerfile` from the GitHub repository `zilicstech/bulkgo-api`. The deploy is started from the Google Cloud console, not from this machine.

The database is PostgreSQL on DigitalOcean.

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

1. In DigitalOcean, allow the Cloud Run service to reach the database. Cloud Run outbound addresses are not fixed, so the database trusted sources must allow that connection. Keep SSL required.
2. Open `.env.production` on this machine and replace every `REPLACE_` value, including the DigitalOcean host, database name, user, and password. Do not commit that file.
3. In the Google Cloud console, open Cloud Run and connect the GitHub repository `zilicstech/bulkgo-api`.
4. Set the branch to `main`, the build context to `/`, and the build type to Dockerfile.
5. Set the service environment from `.env.production`.
6. Allow unauthenticated invocations. The API checks its own sign-in token.

Cloud Run sets `PORT`. The service must use `SPRING_PROFILES_ACTIVE=prod`. Startup fails if a production secret is missing, still a local value, still points at localhost, or if the database URL does not require SSL.

On the first start against an empty database, Flyway creates the public tables. Creating a tenant then creates that tenant's schema. Set that tenant's runner URL on the admin Server tab before any order is run. A tenant with no runner URL is not sent for execution.

The frontend calls this API from the server. After the service has an HTTPS URL, set the Firebase `BFF_URL` to that URL.

## What to watch

`/actuator/health` on this process. The production profile exposes health only.
