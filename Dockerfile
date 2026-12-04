FROM eclipse-temurin:21-jdk-alpine
WORKDIR /app
COPY BACKEND_FOLDER/ ./
COPY FRONTEND_FOLDER/ ./frontend/
RUN javac -cp ".:lib/*" *.java
EXPOSE 8080
CMD ["sh", "-c", "java -cp '.:lib/*' Main"]