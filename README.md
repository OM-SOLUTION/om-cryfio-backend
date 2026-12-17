# omcryfio-backend

Secure REST API for OM-Cryfio: authentication (SRP-6a + device-bound sessions), end-to-end encrypted file metadata, key envelopes, recycle bin and storage coordination with Azure Blob Storage.

## Run locally (dev)

1. Copy `.env.example` to `.env` and fill in the values.
2. Start PostgreSQL and Redis: `docker compose up -d`
3. Run the app with the `dev` profile.