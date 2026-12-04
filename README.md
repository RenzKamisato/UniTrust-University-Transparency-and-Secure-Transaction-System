<div align="center">

# 🎓 UniTrust
### University Transparency and Secure Transaction System

*Clear funds. Honest transactions. A more trusting university community.* 💖

<br>

![Java](https://img.shields.io/badge/Backend-Java-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)
![MySQL](https://img.shields.io/badge/Database-MySQL-4479A1?style=for-the-badge&logo=mysql&logoColor=white)
![Frontend](https://img.shields.io/badge/Frontend-HTML%20%7C%20CSS%20%7C%20JS-E34F26?style=for-the-badge&logo=html5&logoColor=white)
![Course](https://img.shields.io/badge/Course-OOP%20101-FF69B4?style=for-the-badge)
![Focus](https://img.shields.io/badge/Focus-Audit%20%26%20Trust-7C3AED?style=for-the-badge)

[About](#-about) •
[Features](#-features) •
[Architecture](#-architecture) •
[Database](#-database) •
[Getting Started](#-getting-started) •
[Team](#-team)

</div>

---

## 🌸 About

**UniTrust** is a university budget transparency system built as an **Object-Oriented Programming (OOP)** project. It makes the handling of budget allocations, fund requests, and transaction verification **clear, traceable, and tamper-evident**.

Every important record is chained together using a blockchain-style ledger, so any change to past data can be detected, which makes auditing simple and trustworthy.

---

## ✨ Features

| | Feature | Description |
|---|---|---|
| 🔍 | **Transparent Budgeting** | Budget envelopes and department allocations are easy to follow from top to bottom. |
| 📝 | **Fund Request Workflow** | Submit, review, and track fund requests with supporting documents. |
| 🔗 | **Tamper-Evident Ledger** | Records are stored as hashed blocks, so edits to past entries are detectable. |
| 👥 | **Role-Based Design** | Students, Department Heads, Admin Officers, and Auditors each have their own responsibilities. |
| 🔐 | **Security-First Practices** | Hashing utilities and environment-based credentials keep secrets out of source code. |
| 🖥️ | **Backend + Frontend** | Java OOP backend paired with an HTML web interface. |

---

## 🗺️ Architecture

```text
┌───────────────────────────────────────────────────────────────┐
│                      🖥️  FRONTEND LAYER                       │
│                  UniTrustHTML (HTML / CSS / JS)               │
└───────────────────────────────┬───────────────────────────────┘
                                │  requests / interactions
                                ▼
┌───────────────────────────────────────────────────────────────┐
│                     ☕  BACKEND (JAVA OOP)                     │
│                                                               │
│   👥 Users & Roles      ⚙️ Core Services      🔐 Data & Security │
│   ─────────────────     ────────────────      ─────────────── │
│   User                  BudgetService         Block           │
│   Student               RequestService        HashUtil        │
│   AdminOfficer          UniversityCatalog     DBConnection    │
│   DepartmentHead        FundAllocation        Json            │
│   Auditor               FundRequest                           │
└───────────────────────────────┬───────────────────────────────┘
                                │  JDBC (SSL)
                                ▼
┌───────────────────────────────────────────────────────────────┐
│                  🗄️  MySQL DATABASE (cloud-hosted)             │
└───────────────────────────────────────────────────────────────┘
```

---

## 🧩 OOP Components

- **👥 Users & Actors:** `User`, `Student`, `AdminOfficer`, `DepartmentHead`, `Auditor` represent the different people using the system and what each is allowed to do.
- **💰 Funds & Requests:** `FundAllocation`, `FundRequest`, `BudgetService`, `RequestService`, `UniversityCatalog` manage budgets, requests, and catalog records.
- **🔐 Security & Data:** `Block`, `HashUtil`, `DBConnection`, `Json` handle hashing, ledger integrity, database connectivity, and serialization.
- **🚀 Entry Point:** `Main.java` is where the backend application starts.
- **🌐 Frontend:** `UniTrustHTML` contains the user-facing pages.

---

## 🗄️ Database

UniTrust stores its data in a MySQL database with the following tables:

| Table | Purpose |
|---|---|
| `users` | System accounts and their roles |
| `budget_envelopes` | Top-level budget pools |
| `department_allocations` | Funds assigned to each department |
| `fund_requests` | Requests submitted for funding |
| `request_documents` | Supporting documents attached to requests |
| `ledger_blocks` | Hash-chained records for audit and verification |

---

## 🚀 Getting Started

### 1️⃣ Clone the repository

```bash
git clone https://github.com/RenzKamisato/UniTrust-University-Transparency-and-Secure-Transaction-System.git
cd UniTrust-University-Transparency-and-Secure-Transaction-System
```

### 2️⃣ Configure database credentials

UniTrust reads its database settings from **environment variables**, so passwords are never hard-coded or committed to GitHub.

**Windows (PowerShell):**

```powershell
$env:DB_URL="jdbc:mysql://<host>:<port>/<database>?sslMode=REQUIRED"
$env:DB_USER="<your-username>"
$env:DB_PASSWORD="<your-password>"
```

**macOS / Linux:**

```bash
export DB_URL="jdbc:mysql://<host>:<port>/<database>?sslMode=REQUIRED"
export DB_USER="<your-username>"
export DB_PASSWORD="<your-password>"
```

> ⚠️ **Never commit real credentials.** Variables set this way only last for the current terminal session, so run the app from the same window.

### 3️⃣ Compile and run the backend

Make sure the **MySQL Connector/J** driver is on your classpath, then:

```bash
cd UniTrust_Backend
javac *.java
java Main
```

### 4️⃣ Open the frontend

Open any `.html` file inside the `UniTrustHTML` folder in your browser (or use Live Server in VS Code).

---

## 📸 Screenshots

> Add your images to a `screenshots/` folder and update the paths below.

| Section | Preview |
|---|---|
| 🏠 Home / Frontend UI | `![Frontend UI](./screenshots/frontend-home.png)` |
| 📋 Dashboard / Requests | `![Dashboard](./screenshots/dashboard.png)` |
| ⚙️ Backend Console | `![Backend](./screenshots/backend-run.png)` |

---

## 📁 Repository Structure

```text
UniTrust-University-Transparency-and-Secure-Transaction-System/
├── 📂 UniTrust_Backend/        # Java OOP backend
│   ├── AdminOfficer.java
│   ├── Auditor.java
│   ├── Block.java
│   ├── BudgetService.java
│   ├── DBConnection.java
│   ├── DepartmentHead.java
│   ├── FundAllocation.java
│   ├── FundRequest.java
│   ├── HashUtil.java
│   ├── Json.java
│   ├── Main.java
│   ├── RequestService.java
│   ├── Student.java
│   ├── UniversityCatalog.java
│   └── User.java
├── 📂 UniTrustHTML/            # Frontend pages and assets
├── .gitignore                  # Ignores build output and IDE files
└── README.md                   # You are here ✨
```

---

## 👩‍💻 Team

**Team 12: OOPZ OOPZ OOPZ**
Batangas State University, Alangilan Campus

- **RenzKamisato**: Repository maintainer
- **craine01**: Contributor

---

<div align="center">

Made with ☕, 💻, and 💖 for **OOP 101**

⭐ *If you like this project, give it a star!* ⭐

</div>
