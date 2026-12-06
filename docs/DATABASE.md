# Database Configuration

UniTrust uses MySQL through the MySQL Connector/J driver.

## Connection settings

The connection is configured in `backend/DBConnection.java`. The current fallback values are:

- JDBC URL: `jdbc:mysql://localhost:3306/unitrust_db?useSSL=false&serverTimezone=UTC`
- Username: `root`
- Password: empty string

The application can override these values through environment variables:

- `DB_URL`
- `DB_USER`
- `DB_PASSWORD`

Do not store real credentials in source files or commit them to GitHub.

## Database setup requirement

The current repository snapshot does **not** include a SQL schema or database export. The MySQL database therefore needs to be provisioned separately with the tables and columns expected by the Java backend before the application can use database-backed features.

For a reproducible academic submission, add a sanitized SQL setup script or schema export here (for example, `docs/database/unitrust_schema.sql`). Remove personal data and credentials before exporting. Do not include production data.

## JDBC driver

The MySQL Connector/J dependency is stored in:

`backend/lib/mysql-connector-j-26.10.0.jar`

The compile and run commands in [SETUP.md](SETUP.md) include this library on the Java classpath.
