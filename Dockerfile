# Site + API da triagem num serviço só (Render, Koyeb, Railway ou qualquer host com Docker).
#
# docker build -t triagem .
# docker run -p 8080:8080 triagem
#
# O host define PORT (o Render usa 10000); o servidor lê essa variável.
# Os dados ficam só em memória: reiniciar o container zera as filas.

# ---------- 1. Compila o backend (Maven + JDK 17) ----------
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /build

# Baixa os plugins do Maven antes de copiar o código: muda menos, fica no cache do Docker.
COPY backend/pom.xml ./
RUN mvn -B -q dependency:go-offline

COPY backend/src ./src
# Os testes rodam na máquina de quem desenvolve (mvnw test); aqui só empacota.
RUN mvn -B -q -DskipTests package

# ---------- 2. Imagem final: só o JRE, o jar e o site ----------
FROM eclipse-temurin:17-jre
WORKDIR /app

RUN useradd --system --uid 10001 triagem

COPY --from=build /build/target/triagem-hospitalar.jar ./triagem-hospitalar.jar
COPY html ./site/html
COPY css ./site/css
COPY js ./site/js

# Horário de Brasília nos horários de chegada, triagem e atendimento. Fila padrão: heap (PriorityQueue).
ENV SITE_DIR=/app/site \
    PORT=8080 \
    FILA_ESTRUTURA=heap \
    TZ=America/Sao_Paulo \
    JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC"

USER triagem
EXPOSE 8080

CMD ["sh", "-c", "exec java $JAVA_OPTS -Duser.timezone=$TZ -jar triagem-hospitalar.jar"]
