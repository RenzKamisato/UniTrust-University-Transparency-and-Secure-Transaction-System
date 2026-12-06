FROM eclipse-temurin:21-jdk-alpine

WORKDIR /app

# Copy the Java source and JDBC driver, then place frontend pages beside the server.
COPY backend/ /tmp/backend/
COPY frontend/ ./frontend/

RUN mkdir -p /app/lib \
 && find /tmp/backend -name "*.java" -exec cp {} /app/ \; \
 && find /tmp/backend -name "*.jar" -exec cp {} /app/lib/ \; \
 && rm -rf /tmp/backend \
 && javac -cp "lib/*" /app/*.java

EXPOSE 8080

CMD ["sh", "-c", "java -cp '.:lib/*' Main"]
