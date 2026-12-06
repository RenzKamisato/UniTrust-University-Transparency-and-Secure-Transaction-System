# Setup Guide

## Requirements

- Java Development Kit (JDK) 21 or later
- MySQL Server
- Git (for cloning the repository)
- A terminal or IDE such as Visual Studio Code

The MySQL Connector/J driver is included in `backend/lib/`.

## 1. Clone the repository

```bash
git clone https://github.com/RenzKamisato/UniTrust-University-Transparency-and-Secure-Transaction-System.git
cd UniTrust-University-Transparency-and-Secure-Transaction-System
```

## 2. Prepare the database

Create or select the MySQL database used by your project. The current local default configured in `DBConnection.java` is:

- URL: `jdbc:mysql://localhost:3306/unitrust_db?useSSL=false&serverTimezone=UTC`
- Username: `root`
- Password: empty by default

The database must already be provisioned with the tables expected by the application. See [DATABASE.md](DATABASE.md) for the current repository limitation and credential guidance.

## 3. Configure database environment variables

Set these variables in the same terminal session used to run the application.

**Windows PowerShell:**

```powershell
$env:DB_URL="jdbc:mysql://localhost:3306/unitrust_db?useSSL=false&serverTimezone=UTC"
$env:DB_USER="root"
$env:DB_PASSWORD="your-mysql-password"
```

**macOS / Linux:**

```bash
export DB_URL="jdbc:mysql://localhost:3306/unitrust_db?useSSL=false&serverTimezone=UTC"
export DB_USER="root"
export DB_PASSWORD="your-mysql-password"
```

Adjust the values to match your MySQL installation. Never commit real credentials.

## 4. Compile the backend

From the repository root:

```bash
cd backend
javac -cp "lib/*" *.java
```

## 5. Run the application

**Windows PowerShell:**

```powershell
java -cp ".;lib/*" Main
```

**macOS / Linux:**

```bash
java -cp ".:lib/*" Main
```

The server uses port 8080 by default. Open:

`http://localhost:8080/index.html`

If the `PORT` environment variable is set, the server uses that port instead.

## 6. Stop the server

Press `Ctrl + C` in the terminal running the Java application.

## Troubleshooting

- **MySQL driver not found:** Confirm that `backend/lib/mysql-connector-j-26.10.0.jar` exists and that the classpath includes `lib/*`.
- **Database connection error:** Check that MySQL is running and that `DB_URL`, `DB_USER`, and `DB_PASSWORD` match your database.
- **Port already in use:** Stop the other process using port 8080 or set a different `PORT` value.
- **Page not found:** Run the Java server from the `backend` directory so it can locate the sibling `frontend` directory.
