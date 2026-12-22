# BulkGo API

Spring Boot API for the BulkGo portal. Cloud Run builds this repository from GitHub. See `deploy/DEPLOY.md`.

Secrets stay in `.env` locally and in `.env.production` for Cloud Run. Neither file is committed. `.env.example` lists the names.
