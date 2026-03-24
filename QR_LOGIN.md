# QR Code Login — Scanner App

## Overview

Allows the scanner device (no Google Play Services required) to log in by displaying a QR code that a logged-in website user scans to approve.

---

## How It Works

### On the Scanner (App)

1. Tap the **person icon** → **"Login with QR Code"**
2. The app generates a unique `session_id` and calls the server to create a QR session
3. A QR code is displayed on screen — it contains:
   ```json
   {
     "session_id": "uuid-here",
     "qr_token": "64-char-token",
     "api_base": "https://iot.jaundre.buffalo.vet/api"
   }
   ```
4. The app polls the server every 3 seconds waiting for approval
5. Once approved → token is saved → app navigates to the home screen automatically

QR codes expire after **5 minutes**. Tap **Refresh** if it expires.

---

### On the Website

1. Log in to the website on another phone or computer
2. Navigate to the **QR Scan Login** page
3. Scan the QR code displayed on the scanner device
4. The website calls `POST /api/qr-auth/approve` with the `session_id` and `qr_token`
5. The server issues a bearer token to the scanner — login complete

---

## API Endpoints

| Method | Endpoint | Auth | Called By |
|--------|----------|------|-----------|
| `POST` | `/api/qr-auth/initiate` | None | Scanner app |
| `GET` | `/api/qr-auth/status?session_id=xxx` | None | Scanner app (polling) |
| `POST` | `/api/qr-auth/approve` | Bearer token | Website |

### POST `/api/qr-auth/initiate`
**Request:**
```json
{ "session_id": "uuid", "device_fingerprint": "device-id" }
```
**Response:**
```json
{ "qr_token": "64-char-string", "expires_at": "2026-03-22T15:30:00Z" }
```

### GET `/api/qr-auth/status?session_id=xxx`
**Response (pending):** `{ "status": "pending" }`  
**Response (approved):** `{ "status": "approved", "token": "bearer-token", "user": { "id": 1, "email": "...", "name": "..." } }`  
**Response (expired):** `{ "status": "expired" }`

### POST `/api/qr-auth/approve`
**Request:**
```json
{ "session_id": "uuid", "qr_token": "64-char-string" }
```
**Response:** `{ "status": "approved" }`

---

## Database Table

```sql
CREATE TABLE qr_auth_sessions (
    session_id       VARCHAR(255) PRIMARY KEY,
    qr_token         VARCHAR(128) NOT NULL UNIQUE,
    device_fingerprint VARCHAR(255) NULL,
    status           ENUM('pending', 'approved', 'expired') DEFAULT 'pending',
    expires_at       TIMESTAMP NOT NULL,
    approved_user_id BIGINT UNSIGNED NULL,
    bearer_token     TEXT NULL,
    created_at       TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (approved_user_id) REFERENCES users(id) ON DELETE SET NULL
);
```

---

## Token

The returned bearer token is a **Laravel Passport personal access token** — use it the same as a normal login token:

```
Authorization: Bearer 1|abc123def456...
```
