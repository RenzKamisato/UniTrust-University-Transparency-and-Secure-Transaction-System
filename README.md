# UniTrust
## University Transparency and Secure Transaction System

UniTrust is a university fund-request and financial-transparency application developed as an Object-Oriented Programming (OOP) project. It provides a public-facing financial dashboard, request tracking, role-based staff workflows, and a hash-linked ledger for recording and reviewing transactions.

**Institution:** Batangas State University – The National Engineering University, Alangilan Campus  
**Course:** OOP 101  
**Team:** Team 12 – OOPZ OOPZ OOPZ

## Main features

- Public dashboard for viewing university financial information.
- Fund-request submission and request-status tracking.
- Role-based workflows for Students, Department Heads, Auditors, and Admin Officers.
- Budget and allocation management.
- Hash-linked ledger records that help reveal changes to recorded entries.
- Java HTTP server with a MySQL database connection.

## Technology stack

| Layer | Technology |
|---|---|
| Frontend | HTML, CSS, JavaScript |
| Backend | Java 21 |
| Database | MySQL |
| Database connectivity | MySQL Connector/J |
| Containerization | Docker |

## Repository structure

```text
UniTrust/
├── frontend/                  # Browser pages and user interface
│   ├── index.html
│   ├── dashboard.html
│   ├── login.html
│   ├── allocation.html
│   ├── request.html
│   ├── tracking.html
│   ├── ledger.html
│   ├── auditor.html
│   └── approval.html
│
├── backend/                   # Java application
│   ├── Main.java              # HTTP server and API endpoints
│   ├── User.java              # Base user model
│   ├── Student.java
│   ├── DepartmentHead.java
│   ├── Auditor.java
│   ├── AdminOfficer.java
│   ├── BudgetService.java
│   ├── RequestService.java
│   ├── FundAllocation.java
│   ├── FundRequest.java
│   ├── UniversityCatalog.java
│   ├── Block.java
│   ├── HashUtil.java
│   ├── DBConnection.java
│   ├── Json.java
│   └── lib/
│       └── mysql-connector-j-26.10.0.jar
│
├── docs/                      # Project and setup documentation
│   ├── ARCHITECTURE.md
│   ├── SETUP.md
│   └── DATABASE.md
│
├── .gitignore
├── Dockerfile
└── README.md
```

## Getting started

Read [docs/SETUP.md](docs/SETUP.md) for the complete local setup instructions.

Quick start on Windows PowerShell:

```powershell
cd backend
javac -cp "lib/*" *.java
java -cp ".;lib/*" Main
```

Then open [http://localhost:8080/index.html](http://localhost:8080/index.html).

On macOS or Linux, use `java -cp ".:lib/*" Main` for the run command.

The backend expects a MySQL database. Configure `DB_URL`, `DB_USER`, and `DB_PASSWORD` as environment variables when your database settings differ from the local defaults. See [docs/DATABASE.md](docs/DATABASE.md).

## Application architecture

The browser loads pages from the frontend folder. The Java application serves the pages and provides API routes for authentication, dashboard data, ledger records, budgets, and fund requests. Java connects to MySQL through JDBC.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the component overview and API route groups.

## Object-Oriented Programming

The backend includes a base `User` class and role-specific classes for Student, Department Head, Auditor, and Admin Officer. The project also uses service and model classes to separate request handling, budget operations, and ledger-related responsibilities.

## Team

**Team 12 – OOPZ OOPZ OOPZ**

- **RenzKamisato** – Repository maintainer
- **craine01** – Contributor

---

This repository contains the application source code and project documentation. Do not commit real database passwords, private keys, or other credentials.
