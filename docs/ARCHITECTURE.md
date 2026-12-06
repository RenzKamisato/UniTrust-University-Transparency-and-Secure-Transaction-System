# System Architecture

## Overview

UniTrust is organized into three main parts:

1. **Frontend** – HTML pages, styles, and browser-side JavaScript in `frontend/`.
2. **Backend** – Java HTTP server, application models, services, and database connection in `backend/`.
3. **Database** – MySQL database accessed by the backend through JDBC.

## Request flow

```text
User's browser
     |
     | Loads HTML pages and sends API requests
     v
Java HTTP server (Main.java)
     |
     +---- Authentication handlers
     |
     +---- Dashboard and ledger handlers
     |
     +---- Budget handlers
     |
     +---- Fund-request and tracking handlers
     |
     v
Service and model classes
     |
     v
DBConnection.java
     |
     v
MySQL database
```

The Java server also serves the frontend HTML pages. When running locally, start the server from the `backend/` directory; the frontend is located in the sibling `frontend/` directory.

## Backend responsibilities

| Class or group | Responsibility |
|---|---|
| `Main` | Starts the HTTP server, registers API routes, handles sessions, and serves frontend pages |
| `User` | Base user model and role-based user creation |
| `Student`, `DepartmentHead`, `Auditor`, `AdminOfficer` | Role-specific user types |
| `BudgetService` | Budget and allocation operations |
| `RequestService` | Fund-request workflow operations |
| `FundAllocation`, `FundRequest` | Data models for allocations and requests |
| `UniversityCatalog` | University and department-related catalog data |
| `Block`, `HashUtil` | Hash-linked ledger data and hashing utilities |
| `DBConnection` | MySQL JDBC connection |
| `Json` | JSON serialization and parsing support |

## API route groups

The backend registers the following route groups in `Main.java`:

- `/api/auth/*` – login, signup, current session, logout, and university options.
- `/api/ledger` – ledger data.
- `/api/dashboard` – public dashboard data.
- `/api/tracking` – request tracking.
- `/api/budgets/*` – budget and allocation data.
- `/api/requests` – fund-request submission and workflow operations.

For the exact request methods and payloads, refer to the handler implementations in `backend/Main.java` and the service classes.
