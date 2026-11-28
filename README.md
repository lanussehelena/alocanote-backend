# 💻 AlocaNote — Backend (API RESTful)

![Java](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.3.4-6DB33F?logo=springboot&logoColor=white)
![Spring Security](https://img.shields.io/badge/Spring_Security-JWT_%2B_RBAC-6DB33F?logo=springsecurity&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-Neon_%2F_Flyway-4169E1?logo=postgresql&logoColor=white)
![Firebase Admin](https://img.shields.io/badge/Firebase_Admin-9.3.0-FFCA28?logo=firebase&logoColor=black)
![Docker](https://img.shields.io/badge/Docker-Render_Deploy-2496ED?logo=docker&logoColor=white)

API RESTful corporativa do **AlocaNote** — sistema centralizado para gestão, agendamento, rastreabilidade e auditoria de empréstimos de notebooks corporativos em uma loja de móveis planejados em João Pessoa/PB.

O backend substitui o controle informal via grupos de mensagens por um fluxo automatizado e seguro com **autenticação JWT + Firebase**, **verificação obrigatória de e-mail**, **recuperação e sincronização de senha**, **controle de acesso por perfil (RBAC)**, **trava anti-conflito de horários**, **check-in geolocalizado** e **devolução auditada com foto**.

---

## 📌 Índice

- [Funcionalidades Principais](#-funcionalidades-principais)
- [Tecnologias e Dependências](#-tecnologias-e-dependências)
- [Arquitetura do Projeto](#-arquitetura-do-projeto)
- [Segurança, Autenticação e RBAC](#-segurança-autenticação-e-rbac)
- [Endpoints da API](#-endpoints-da-api)
- [Banco de Dados, Migrations e Seed Inicial](#-banco-de-dados-migrations-e-seed-inicial)
- [Variáveis de Ambiente](#-variáveis-de-ambiente)
- [Como Executar Localmente](#-como-executar-localmente)
- [Testes Automatizados](#-testes-automatizados)
- [Deploy com Docker e Render](#-deploy-com-docker-e-render)
- [Equipe de Desenvolvimento](#-equipe-de-desenvolvimento)

---

## ✨ Funcionalidades Principais

### 🔐 Autenticação, Verificação de E-mail e Recuperação de Senha
- **Cadastro e Login com E-mail e Senha**: Senhas criptografadas com `BCryptPasswordEncoder` e geração de token **JWT (HMAC-SHA256)** com validade de 30 dias.
- **Verificação Obrigatória de E-mail**: Novos cadastros iniciam com `emailVerified = false` e têm o login bloqueado (`POST /auth/login` e `POST /auth/firebase`) até a confirmação do e-mail via link do Firebase (mantendo a conta seed `admin@alocanote.com` liberada).
- **Integração com Firebase Authentication & Conta Google**: Suporte a login/sincronização via `POST /auth/firebase` e `POST /auth/google` com verificação pelo Firebase Admin SDK (ou decodificação JWT em modo local).
- **Recuperação e Sincronização de Senha**:
  - `POST /auth/forgot-password`: Valida a existência da conta e provisiona/vincula o usuário no Firebase Admin SDK quando disponível.
  - `POST /auth/reset-password`: Valida o token do Firebase após a redefinição e sincroniza a nova senha criptografada no PostgreSQL.
  - Sincronização automática de senha ao alterar pelo perfil (`PUT /users/me`) ou ao autenticar via Firebase.

### 💻 Gestão de Equipamentos (Notebooks)
- CRUD completo de notebooks com controle de status em tempo real (`DISPONIVEL`, `EM_USO`, `MANUTENCAO`).
- Operações de criação, edição e exclusão protegidas exclusivamente para perfil `ADMINISTRADOR`.
- Atualização automática do status do notebook durante o check-in e a finalização da reserva.

### 📅 Reservas, Check-in GPS e Devolução com Foto
- **Trava Anti-Conflito**: Validação automática de sobreposição de horários para evitar reservas simultâneas no mesmo equipamento.
- **Ciclo de Vida Completo**: `AGENDADO` → `CHECKED_IN` → `FINALIZADO` (ou `CANCELADO`).
- **Check-in de Retirada (`PATCH /reservations/{id}/check-in`)**: Registra tipo de local (`LOJA` ou `OUTRO_LOCAL`), endereço, latitude, longitude e data/hora da retirada.
- **Devolução Auditada (`PATCH /reservations/{id}/finish`)**: Registra local, coordenadas GPS, timestamp de devolução e foto comprobatória (`returnPhotoUrl`).
- **Calendário de Reservas (`GET /reservations/calendar`)**: Consulta filtrável por mês e ano.

### 👤 Gestão de Usuários e Perfis
- Consulta e edição do próprio perfil (`GET /users/me` e `PUT /users/me`), incluindo endereço, foto de perfil em Base64 (`length = 10485760`), cargo e alteração de senha mediante senha atual.
- Painel Master Administrativo (`GET /users`, `PUT /users/{id}`, `DELETE /users/{id}`) com proteção contra exclusão do administrador principal (`admin@alocanote.com`) e limpeza segura das reservas vinculadas.

---

## 🛠 Tecnologias e Dependências

| Tecnologia | Versão | Finalidade |
| :--- | :--- | :--- |
| **Java** | `21` | Linguagem principal (LTS) |
| **Spring Boot** | `3.3.4` | Framework base (`web`, `data-jpa`, `security`, `validation`) |
| **Spring Security** | `6.x` | Autenticação stateless, filtro JWT/Firebase, CORS e `@EnableMethodSecurity` |
| **Auth0 Java JWT** | `4.4.0` | Geração e validação de tokens JWT (`HMAC256`) |
| **Firebase Admin SDK** | `9.3.0` | Verificação de ID Tokens, provisionamento e sincronização de contas/senhas |
| **PostgreSQL Driver** | Runtime | Persistência em produção (Neon / Supabase PostgreSQL) |
| **Flyway** | `core` + `postgresql` | Versionamento automático de schema (`V1` a `V5`) |
| **H2 Database** | Test | Banco relacional em memória para execução isolada dos testes |
| **Lombok** | Optional | Redução de boilerplate em entidades e DTOs |
| **JUnit 5 + Mockito** | Spring Test | Suíte automatizada de testes unitários e de integração |

---

## 📂 Arquitetura do Projeto

O backend segue uma arquitetura em camadas bem definida dentro do módulo `api/`:

```mermaid
flowchart LR
    Client["App Mobile / Web\n(alocanote.vercel.app)"] -->|HTTP + Bearer Token| Filter["SecurityFilter\n(JWT / Firebase)"]
    Filter --> Controller["Controllers REST\n(Auth, Users, Notebooks,\nReservations, Locations, Health)"]
    Controller --> Service["Services\n(Regras de Negócio & Transações)"]
    Service --> Repo["Repositories\n(Spring Data JPA)"]
    Service --> Firebase["Firebase Admin SDK\n(Validação & Sync)"]
    Repo --> DB[("PostgreSQL / H2\n+ Flyway Migrations")]
```

```text
alocanote-backend/
├── README.md                                  # Documentação principal do repositório
└── api/
    ├── Dockerfile                             # Build multi-stage Maven + Temurin 21 JRE (Render 512 MB)
    ├── pom.xml                                # Dependências e plugins Maven
    ├── mvnw / mvnw.cmd                        # Maven Wrapper
    └── src/
        ├── main/
        │   ├── java/com/alocanote/api/
        │   │   ├── ApiApplication.java        # Classe principal Spring Boot
        │   │   ├── config/                    # SecurityConfig, CorsConfig, FirebaseConfig, DataInitializer
        │   │   ├── controller/                # Auth, User, Notebook, Reservation, Location, Health
        │   │   ├── dto/
        │   │   │   ├── request/               # DTOs de entrada com Bean Validation (@Valid)
        │   │   │   └── response/              # DTOs de saída desacoplados das entidades JPA
        │   │   ├── exception/                 # GlobalExceptionHandler, BusinessException, ResourceNotFoundException
        │   │   ├── model/
        │   │   │   ├── entity/                # User, Notebook, Reservation, Location
        │   │   │   └── enums/                 # Role, NotebookStatus, ReservationStatus
        │   │   ├── repository/                # UserRepository, NotebookRepository, ReservationRepository, LocationRepository
        │   │   ├── security/                  # SecurityFilter, JwtTokenProvider, UserDetailsServiceImpl
        │   │   └── service/                   # AuthService, UserService, NotebookService, ReservationService, LocationService
        │   └── resources/
        │       ├── application.yaml           # Configurações do servidor, datasource, Flyway, JWT e Firebase
        │       └── db/migration/              # Migrations SQL versionadas (V1 a V5)
        └── test/
            ├── java/com/alocanote/api/        # 13 classes de teste (70 testes automatizados)
            └── resources/application.yaml     # Perfil de testes isolado com H2 em memória
```

---

## 🛡️ Segurança, Autenticação e RBAC

- **Sessão Stateless**: Configurada em `SecurityConfig` com `SessionCreationPolicy.STATELESS` e CSRF desabilitado para API REST.
- **Autenticação Dupla no `SecurityFilter`**:
  1. Valida o token JWT emitido pelo próprio backend (`issuer: alocanote-api`).
  2. Caso não seja um JWT próprio, tenta validar como **Firebase ID Token** (somente para e-mails verificados).
- **Rotas Públicas**:
  - `GET /health`, `GET /api/health`
  - `/auth/**`, `/api/auth/**`
  - `POST /users`, `POST /users/register`, `POST /api/users`, `POST /api/users/register`
  - Requisições `OPTIONS` (preflight CORS)
- **Proteção contra Auto-Escalação de Privilégio**:
  - No cadastro comum (`/auth/register`), no login social (`/auth/firebase`) e na edição do próprio perfil (`PUT /users/me`), o backend bloqueia a atribuição do papel `ADMINISTRADOR`.
- **Papéis (`Role`)**:
  - `PROJETISTA`, `CONFERENTE`, `CONSULTOR_VENDAS`, `OUTROS` → `ROLE_USER`
  - `ADMINISTRADOR` → `ROLE_ADMIN` (exigido via `@PreAuthorize("hasRole('ADMIN')")` em rotas administrativas)
- **CORS Flexível**: Configurado para `https://alocanote.vercel.app`, previews `https://alocanote-*.vercel.app`, `http://localhost:*` e `http://127.0.0.1:*`.

---

## 📌 Endpoints da API

> Todos os controladores aceitam ambos os prefixos: com `/api/...` e sem prefixo (ex.: `/api/auth/login` e `/auth/login`).

### 🩺 Health Check
| Método | Rota | Acesso | Descrição |
| :---: | :--- | :---: | :--- |
| `GET` | `/health` ou `/api/health` | Público | Verifica se o serviço está ativo (`200 OK`) |

### 🔐 Autenticação (`/auth` ou `/api/auth`)
| Método | Rota | Acesso | Descrição |
| :---: | :--- | :---: | :--- |
| `POST` | `/auth/register` | Público | Cadastra novo colaborador (`emailVerified = false`) |
| `POST` | `/auth/login` | Público | Autentica com e-mail/senha (bloqueia e-mail não verificado) e retorna JWT |
| `POST` | `/auth/firebase` (ou `/auth/google`) | Público | Valida token do Firebase/Google, sincroniza usuário/senha e retorna JWT |
| `POST` | `/auth/forgot-password` | Público | Valida conta existente e prepara recuperação de senha |
| `POST` | `/auth/reset-password` | Público | Sincroniza a nova senha no banco mediante token válido do Firebase |

### 👤 Usuários (`/users` ou `/api/users`)
| Método | Rota | Acesso | Descrição |
| :---: | :--- | :---: | :--- |
| `POST` | `/users` ou `/users/register` | Público | Cadastra novo colaborador |
| `GET` | `/users/me` | Autenticado | Retorna os dados do usuário logado |
| `PUT` | `/users/me` | Autenticado | Atualiza perfil próprio, foto e senha (sincronizando com Firebase Admin) |
| `GET` | `/users` | `ADMIN` | Lista todos os colaboradores cadastrados |
| `PUT` | `/users/{id}` | `ADMIN` | Edita dados e papel de um colaborador |
| `DELETE` | `/users/{id}` | `ADMIN` | Remove um colaborador (protege `admin@alocanote.com`) |

### 💻 Notebooks (`/notebooks` ou `/api/notebooks`)
| Método | Rota | Acesso | Descrição |
| :---: | :--- | :---: | :--- |
| `GET` | `/notebooks` | Autenticado | Lista todos os notebooks e seus status |
| `GET` | `/notebooks/{id}` | Autenticado | Detalhes de um notebook específico |
| `POST` | `/notebooks` | `ADMIN` | Cadastra um novo notebook |
| `PUT` | `/notebooks/{id}` | `ADMIN` | Atualiza informações ou status do notebook |
| `DELETE` | `/notebooks/{id}` | `ADMIN` | Remove um notebook |

### 📅 Reservas (`/reservations` ou `/api/reservations`)
| Método | Rota | Acesso | Descrição |
| :---: | :--- | :---: | :--- |
| `POST` | `/reservations` (ou `/reservations/agendar`) | Autenticado | Cria agendamento com validação de conflito de horários |
| `GET` | `/reservations` | Autenticado | Lista as reservas do colaborador autenticado |
| `GET` | `/reservations/all` | `ADMIN` | Lista todas as reservas corporativas |
| `GET` | `/reservations/calendar?month=&year=` | Autenticado | Lista reservas para exibição em calendário |
| `GET` | `/reservations/{id}` | Autenticado | Busca detalhes de uma reserva específica |
| `PATCH` | `/reservations/{id}/check-in` | Autenticado | Registra retirada do notebook (tipo de local, endereço e GPS) |
| `PATCH` | `/reservations/{id}/finish` (ou `/check-out`) | Autenticado | Finaliza devolução com local, GPS e foto comprobatória |
| `PATCH` | `/reservations/{id}/cancel` | Autenticado | Cancela uma reserva pendente |
| `DELETE` | `/reservations/{id}` | `ADMIN` | Exclui permanentemente uma reserva |

### 📍 Locais (`/locations` ou `/api/locations`)
| Método | Rota | Acesso | Descrição |
| :---: | :--- | :---: | :--- |
| `GET` | `/locations` | Autenticado | Lista locais de retirada pré-cadastrados |
| `GET` | `/locations/cep/{cep}` | Autenticado | Consulta local/endereço por CEP |

---

## 🗄️ Banco de Dados, Migrations e Seed Inicial

### Migrations Flyway (`api/src/main/resources/db/migration/`)
| Versão | Arquivo | Descrição |
| :---: | :--- | :--- |
| `V1` | `V1__criar_tabelas_iniciais.sql` | Criação das tabelas `tb_user`, `tb_notebook`, `locations` e `reservations` |
| `V2` | `V2__adicionar_notebook_na_reserva.sql` | Vínculo de notebook na tabela de reservas |
| `V3` | `V3__adicionar_cep_e_dados_locais.sql` | Inclusão de CEP e dados de localização |
| `V4` | `V4__ajustar_autenticacao_firebase_email.sql` | Telefone opcional e colunas `password`, `firebase_uid`, `auth_provider`, `email_verified` |
| `V5` | `V5__ajustar_tamanho_foto_perfil.sql` | Ampliação da coluna `profile_picture_url` para suportar imagens em Base64 |

### Seed Inicial (`DataInitializer`)
Na inicialização da aplicação, caso o banco ainda não possua registros iniciais, são criados automaticamente:
- **Administrador padrão:** `admin@alocanote.com` / `admin123` (`ROLE_ADMIN`, `emailVerified = true`)
- **Locais iniciais:** `Loja`, `Casa de um colega`, `Outro local`
- **Notebooks iniciais:** `Dell Inspiron 15`, `Dell Latitude 3420`, `Lenovo ThinkPad E14`

---

## 🔑 Variáveis de Ambiente

A aplicação importa automaticamente arquivos `.env` (da raiz ou de `api/.env`) via `spring.config.import` em `api/src/main/resources/application.yaml`:

```env
# Porta do servidor (padrão local: 8082; no Render é injetada automaticamente via PORT)
PORT=8082

# Banco de Dados PostgreSQL (Neon / Supabase)
SPRING_DATASOURCE_URL=jdbc:postgresql://<host>/<database>?sslmode=require
SPRING_DATASOURCE_USERNAME=<usuario>
SPRING_DATASOURCE_PASSWORD=<senha>

# Hibernate / JPA (opcional)
JPA_DDL_AUTO=update
JPA_SHOW_SQL=false

# Segurança JWT
JWT_SECRET=sua-chave-secreta-segura-em-producao

# Firebase Admin SDK (opcional localmente; sem credenciais opera em modo fallback JWT)
FIREBASE_PROJECT_ID=
FIREBASE_CREDENTIALS_PATH=
FIREBASE_CREDENTIALS_JSON=
```

---

## 🚀 Como Executar Localmente

### Pré-requisitos
- **Java JDK 21** instalado.
- **Maven** (ou utilizar o wrapper `./mvnw` / `.\mvnw.cmd` incluso no projeto).
- Arquivo `.env` configurado com as credenciais do PostgreSQL (ou perfil H2 para testes).

### Passo a Passo

1. **Clone o repositório e acesse o módulo `api`:**
   ```bash
   git clone https://github.com/lanussehelena/alocanote-backend.git
   cd alocanote-backend/api
   ```

2. **Execute a aplicação:**
   - **Linux / macOS:**
     ```bash
     ./mvnw spring-boot:run
     ```
   - **Windows (PowerShell / CMD):**
     ```powershell
     .\mvnw.cmd spring-boot:run
     ```

3. **Verifique se a API está no ar:**
   - Acesse: `http://localhost:8082/health`
   - Resposta esperada: `AlocaNote Backend is running!`

---

## 🧪 Testes Automatizados

O projeto conta com **70 testes automatizados** distribuídos em **13 classes** cobrindo controllers, services, repositories, segurança JWT/Filter e contexto Spring (rodando isoladamente com **H2 em memória**):

```bash
cd api
./mvnw test
```

No Windows:
```powershell
cd api
.\mvnw.cmd test
```

---

## 🐳 Deploy com Docker e Render

O arquivo `api/Dockerfile` utiliza **build multi-stage** otimizado para o limite de **512 MB de RAM** do plano gratuito do Render:
- **Etapa 1 (Build):** `maven:3.9.6-eclipse-temurin-21` executando `mvn clean package -DskipTests`.
- **Etapa 2 (Runtime):** `eclipse-temurin:21-jre-alpine` com flags otimizadas para cold start e baixo consumo de memória:
  ```text
  JAVA_OPTS="-XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xmx384m -Xss512k"
  ```

### Configuração recomendada no Render
- **Root Directory:** `api`
- **Runtime:** `Docker`
- **Branch:** `develop`
- **Health Check Path:** `/health`
- **Environment Variables:** `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `JWT_SECRET` (e opcionalmente `FIREBASE_PROJECT_ID` / `FIREBASE_CREDENTIALS_JSON`).

---

## 👭 Equipe de Desenvolvimento

Projeto desenvolvido para a Unidade Curricular de **Programação para Dispositivos Móveis & Projeto Extensionista IV** (Centro Universitário **UNIESP**).

- **Lanusse Silveira** — Desenvolvedora
- **Tamires Carvalho** — Desenvolvedora
