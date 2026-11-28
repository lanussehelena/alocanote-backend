# 💻 AlocaNote — Módulo API (`api/`)

Este diretório contém o código-fonte Spring Boot (Java 21 + Maven) da API RESTful do **AlocaNote**.

> 📖 Para a documentação completa (arquitetura, todos os endpoints, regras de negócio, segurança JWT/Firebase/RBAC, migrations Flyway, variáveis de ambiente e deploy no Render), consulte o **[README principal na raiz do repositório](../README.md)**.

## ⚡ Comandos Rápidos

### Executar localmente
```bash
# Linux / macOS
./mvnw spring-boot:run

# Windows
.\mvnw.cmd spring-boot:run
```
API disponível em `http://localhost:8082` (health check em `GET /health`).

### Rodar os testes automatizados (H2 em memória)
```bash
# Linux / macOS
./mvnw test

# Windows
.\mvnw.cmd test
```

### Gerar o pacote executável (`.jar`)
```bash
./mvnw clean package -DskipTests
```

### Build Docker (mesmo processo usado no Render)
```bash
docker build -t alocanote-api .
docker run -p 8082:8082 --env-file ../.env alocanote-api
```
