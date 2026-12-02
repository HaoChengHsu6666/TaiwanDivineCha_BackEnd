# syntax=docker/dockerfile:1
# 多階段建置：Maven (JDK 17) 打包 → JRE 17 執行。
#   docker build -t taiwan-divine-cha-api .
#   docker run --env-file .env -p 8080:8080 taiwan-divine-cha-api
# 所有設定與密鑰都由環境變數提供 (見 .env.example)；映像檔內不含 .env。

# ---------- build ----------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build

# 先只複製 pom.xml 下載依賴，原始碼變動時可重用這一層快取
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
# 測試在 CI / 本機執行 (需要的 H2 設定在 src/test)，映像檔建置時略過以加快部署
RUN mvn -B -q -DskipTests package \
 && cp target/*.jar /build/app.jar

# ---------- runtime ----------
FROM eclipse-temurin:17-jre-jammy

# 驗證碼圖片以 AWT 繪製文字，精簡 JRE 映像沒有字型 → 安裝 fontconfig + DejaVu 字型
RUN apt-get update \
 && apt-get install -y --no-install-recommends fontconfig fonts-dejavu-core \
 && rm -rf /var/lib/apt/lists/* \
 && groupadd --system app && useradd --system --gid app --home-dir /app app

WORKDIR /app
COPY --from=build /build/app.jar app.jar

# 上傳的商品圖片；雲端容器的檔案系統是暫時的，請掛載持久磁碟到這個路徑 (Render Disk / Railway Volume)
RUN mkdir -p /app/uploads && chown -R app:app /app
ENV APP_UPLOAD_DIR=/app/uploads \
    TZ=Asia/Taipei \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError -Djava.awt.headless=true"

USER app
# Render / Railway 會注入 PORT (application.properties: server.port=${PORT:8080})
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
