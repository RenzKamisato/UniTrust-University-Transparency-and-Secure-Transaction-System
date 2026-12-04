FROM eclipse-temurin:21-jdk-alpine
WORKDIR /app
COPY UniTrust_BackendFolder/ /tmp/backend/
COPY UniTrustHTML/UniTrust2026/ ./frontend/
RUN mkdir -p /app/lib \
 && find /tmp/backend -name "*.java" -exec cp {} /app/ \; \
 && find /tmp/backend -name "*.jar" -exec cp {} /app/lib/ \; \
 && rm -rf /tmp/backend \
 && ls -la /app /app/lib /app/frontend \
 && javac -cp ".:lib/*" /app/*.java
EXPOSE 8080
CMD ["sh", "-c", "java -cp '.:lib/*' Main"]
