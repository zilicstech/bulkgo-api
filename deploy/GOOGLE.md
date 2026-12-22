# Google Cloud for Flipkart mail

One platform-owned OAuth app reads Gmail for every tenant. Each tenant
connects exactly one Google account and signs in once. The publishing status
must be **In production** from day one so Google does not expire the refresh
token after seven days (that expiry applies only to apps left in Testing).

Brand verification and CASA are optional. They only remove the "unverified app"
screen the tenant clicks through on first consent. At 10 to 20 tenants this
stays well inside Google's roughly 100-account cap for an unverified production
app.

## Project

1. Create a Google Cloud project (or reuse the platform project).
2. Enable the **Gmail API** and the **Cloud Pub/Sub API**.
3. Configure the OAuth consent screen:
   - User type: External
   - Publishing status: **In production**
   - Scopes: `https://www.googleapis.com/auth/gmail.readonly`, `openid`, `email`
4. Create an OAuth client of type **Web application**.
   - Authorised redirect URI for local: `http://localhost:8080/api/flipkart/google/callback`
   - Authorised redirect URI for the live API: `https://<api-host>/api/flipkart/google/callback`
5. Copy the client ID and client secret into `/etc/bulk-order/api.env`.

## Pub/Sub

1. Create topic `projects/<project>/topics/gmail-otp`.
2. Grant `gmail-api-push@system.gserviceaccount.com` the role
   `roles/pubsub.publisher` on that topic. Gmail will not start a watch
   without this.
3. Create a push subscription on the topic:
   - Endpoint: `https://<api-host>/internal/google/push`
   - Enable authentication and attach a dedicated service account
   - Audience: the same URL, or a dedicated audience string
4. Put the topic name, audience, and service account email into the env file.

Pub/Sub cannot push to localhost. Local ingest uses
`POST /internal/google/sync/{connectionId}` with header
`X-Bootstrap-Secret` set to `internal.bootstrap-secret`, or the tenant
"Check again" action which re-arms the watch and pulls history.

## Environment

```
BULKORDER_GOOGLE_CLIENT_ID=
BULKORDER_GOOGLE_CLIENT_SECRET=
BULKORDER_GOOGLE_REDIRECT_URI=http://localhost:8080/api/flipkart/google/callback
BULKORDER_GOOGLE_TOPIC=projects/<project>/topics/gmail-otp
BULKORDER_GOOGLE_PUSH_AUDIENCE=https://<api-host>/internal/google/push
BULKORDER_GOOGLE_PUSH_SERVICE_ACCOUNT=<push-sa>@<project>.iam.gserviceaccount.com
BULKORDER_GOOGLE_UI_ORIGIN=http://localhost:3001
```

Leave the client ID blank on a machine that should not offer Google sign-in.
The Flipkart page then shows that Google sign-in is not configured.

## Prove the refresh token lives past seven days

Complete one real consent against a Google account you control. Come back after
day 8 and click **Check again** on the Flipkart page, or call the recheck
endpoint. If the connection stays Connected, production publishing status is
doing its job and tenants will never be asked to sign in twice. If Google
returns `invalid_grant`, the app is still in Testing; switch it to In production
and reconnect that one account.
