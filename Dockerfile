FROM maven:3.9.9-eclipse-temurin-21@sha256:3a4ab3276a087bf276f79cae96b1af04f53731bec53fb2e651aca79e4b10211e AS base
WORKDIR /app
COPY pom.xml .
COPY src ./src

FROM base AS test
COPY tests ./tests
RUN mvn -B test

FROM base AS build
RUN mvn -B -q package -Dmaven.test.skip=true

FROM eclipse-temurin:21-jre@sha256:6685f53f44eb3e4878625c6995e05384066e9d400df2eb18fcc7888740492ec7
WORKDIR /app
COPY --from=build /app/target/bond-engine-0.1.0.jar app.jar
ENTRYPOINT ["java", "-jar", "app.jar"]
CMD ["--sample"]