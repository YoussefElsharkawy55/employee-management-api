# Employee Management API

[![PostgreSQL tests](https://github.com/YoussefElsharkawy55/employee-management-api/actions/workflows/test.yml/badge.svg)](https://github.com/YoussefElsharkawy55/employee-management-api/actions/workflows/test.yml)

A Spring Boot directory for a small HR team. Two editors open Sam's record. One transfers Sam to Support. The other tries to save an older copy. The second request gets **409 Conflict**, keeping the transfer intact.

**Java 21 · Spring Security · JWT · JDBC · PostgreSQL · JUnit**

## Run the example

From the repository root in PowerShell with Docker Compose installed, generate local keys and start the database and API. Keep the same terminal for the example.

```powershell
$env:DB_PASSWORD = [guid]::NewGuid().ToString('N')
$env:JWT_SECRET = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
$env:EDITOR_KEY = [guid]::NewGuid().ToString('N')
$env:VIEWER_KEY = [guid]::NewGuid().ToString('N')
docker compose up -d --build
docker compose logs -f api
```

After the application starts, press Ctrl+C to stop following logs. Reuse the database password on later starts with the same volume.

```powershell
$base = 'http://localhost:8080'
$token = Invoke-RestMethod "$base/token" -Method Post -Headers @{'X-Client-Key'=$env:EDITOR_KEY}
$headers = @{Authorization="Bearer $($token.accessToken)"}
$body = @{name='Sam'; email='sam@example.test'; department='Sales'}
$person = Invoke-RestMethod "$base/employees" -Method Post -Headers $headers -ContentType application/json -Body ($body | ConvertTo-Json)
$body.department = 'Support'
$url = "$base/employees/$($person.id)?version=1"
Invoke-RestMethod $url -Method Put -Headers $headers -ContentType application/json -Body ($body | ConvertTo-Json)
```

Repeat the last command to observe the conflict. Fetch the current record before deciding whether to retry.

| Request | Result |
| --- | --- |
| POST /token with X-Client-Key | 15-minute bearer token for viewer or editor |
| GET /employees?page=0&size=20 | Active employees ordered by name and ID, up to 100 per page |
| GET /employees/{id} | One record, including its current version |
| POST /employees | 201 and a Location header. Emails are unique after lowercasing |
| PUT /employees/{id}?version=1 | Replace name, email and department if active and current |
| DELETE /employees/{id}?version=2 | Deactivate. Use includeInactive=true to list archived records |

## Engineering notes

[The write condition](src/main/java/dev/youssef/employees/Employees.java) checks ID, version and active status in the same SQL statement. A unique constraint guards simultaneous registrations. Archived addresses stay reserved. [Security](src/main/java/dev/youssef/employees/Security.java) separates read and write scopes. This local demo uses shared client keys. A production deployment would need individual identities, key rotation, TLS and an audit trail.

Run `mvn verify` with JDK 21 and Maven 3.9 for [HTTP-layer tests](src/test/java/dev/youssef/employees/DirectoryTest.java) using H2. CI runs the same suite on a fresh PostgreSQL database and builds the container. Use synthetic data. Stop with `docker compose down`.
