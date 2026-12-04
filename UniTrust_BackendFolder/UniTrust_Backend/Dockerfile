FROM eclipse-temurin:21-jdk-alpine
WORKDIR /app
COPY . .
RUN javac -cp ".:lib/*" *.java
EXPOSE 8080
CMD ["sh", "-c", "java -cp '.:lib/*' Main"]