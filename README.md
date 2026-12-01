# om-cryfio-backend
Secure REST API for OM-Cryfio, handling authentication, authorization, encrypted file metadata, key management, sharing, and storage coordination.

## Running tests

The Spring context test uses the `test` profile and expects PostgreSQL,
Redis, and Garage at Docker service hostnames.

Start Docker, then run:

```powershell
docker compose -f compose.test.yaml --profile checks run --rm checks
```