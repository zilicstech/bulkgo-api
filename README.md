# BulkGo API

Spring Boot API for the BulkGo portal. Cloud Run builds the Dockerfile from GitHub. The database is PostgreSQL on DigitalOcean. See `deploy/DEPLOY.md`.

Secrets stay in `.env` locally and in `.env.production` for Cloud Run. Neither file is committed. `.env.example` lists the names.
