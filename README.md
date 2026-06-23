# ☕ Java Chat — Real-Time Chat Application

A self-hosted, real-time chat application built with **Spring Boot + WebSocket (STOMP) + MySQL**,
with both a **web client** (HTML/CSS/JS, served by the backend) and a **JavaFX desktop client**.

Built to spec from the PRD, TRD, App Flow, UI/UX Brief, Database Schema, and Implementation Plan.

---

## 1. Project Structure

```
chat-app/
├── backend/                  # Spring Boot server (REST API + WebSocket + web client)
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/javachat/
│       │   ├── ChatAppApplication.java
│       │   ├── config/        # Security, WebSocket, CORS, exception handling
│       │   ├── controller/    # REST controllers (auth, rooms)
│       │   ├── dto/           # Request/response payload classes
│       │   ├── model/         # JPA entities (User, Room, Message, UserRoom)
│       │   ├── repository/    # Spring Data JPA repositories
│       │   ├── security/      # JWT util, filter, UserDetailsService
│       │   ├── service/       # Business logic (auth, rooms, messages, presence)
│       │   └── websocket/     # STOMP message handlers + disconnect listener
│       └── resources/
│           ├── application.properties
│           ├── data.sql       # seeds default rooms + test user
│           └── static/        # the web client (index.html, css/, js/)
│
├── javafx-client/            # JavaFX desktop client (talks to the same backend)
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/javachat/client/
│       │   ├── ChatClientApp.java
│       │   ├── SessionContext.java
│       │   ├── controller/    # Login, RoomList, Chat screen controllers
│       │   ├── model/         # DTOs mirroring backend payloads
│       │   └── service/       # ApiService (REST), ChatWebSocketService (STOMP over WS)
│       └── resources/
│           ├── fxml/          # login.fxml, room_list.fxml, chat.fxml
│           └── css/styles.css
│
└── database/
    ├── schema.sql             # standalone DDL (matches Document 5 exactly)
    └── data.sql               # standalone seed data
```

---

## 2. Prerequisites

| Tool  | Version |
|-------|---------|
| JDK   | 17 or 21 |
| Maven | 3.6+ |
| MySQL | 8.x |

Verify:
```bash
java -version
mvn -version
mysql --version
```

---

## 3. Database Setup

**Option A — Let the backend create everything automatically (recommended):**
The backend is configured with `spring.jpa.hibernate.ddl-auto=update` and runs `data.sql`
on startup, so it will create the `javachat` database, tables, default rooms, and the test
user automatically the first time it runs — as long as MySQL is running and the credentials
in `application.properties` are correct.

**Option B — Run the SQL scripts manually:**
```bash
mysql -u root -p < database/schema.sql
mysql -u root -p javachat < database/data.sql
```

### Configure credentials

Edit `backend/src/main/resources/application.properties` if your MySQL username/password
differ from the defaults (`root` / `root`):

```properties
spring.datasource.url=jdbc:mysql://localhost:3306/javachat?createDatabaseIfNotExist=true&useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true
spring.datasource.username=root
spring.datasource.password=root
```

### Default seed data

| Type | Value |
|------|-------|
| Test user | username: `testuser`, password: `password` |
| Default rooms | `General`, `Tech-Talk`, `Random` |

---

## 4. Build & Run the Backend

```bash
cd backend
mvn clean package
java -jar target/chat-app-1.0.0.jar
```

Or, for development (auto-restart on changes not enabled, but quicker iteration):
```bash
cd backend
mvn spring-boot:run
```

The server starts on **http://localhost:8080**. You should see Spring Boot's startup banner
and a line confirming the embedded Tomcat server started on port 8080.

### Verify it's running
```bash
curl http://localhost:8080/api/rooms
```
You should get back a JSON array with `General`, `Tech-Talk`, and `Random`.

---

## 5. Use the Web Client

Once the backend is running, just open a browser to:

```
http://localhost:8080
```

The web client (HTML/CSS/JS + Bootstrap 5 + SockJS/STOMP.js, loaded from CDN) is served
directly by Spring Boot as a static site — no separate build step needed.

1. **Login** with `testuser` / `password`, or click the **Register** tab to create a new account.
2. You'll land on the **Room List** screen — join one of the seeded rooms or create a new one.
3. Inside a room you'll see the last 50 messages (history), live messages, join/leave
   notifications, and an online users list that updates in real time.
4. Click **Leave** (or just close the tab) to exit the room.

Open the same URL in a second browser tab/window (or incognito) and log in as a different
user to test real-time messaging between two clients.

---

## 6. Build & Run the JavaFX Desktop Client

The JavaFX client is a **separate Maven project** that talks to the same backend over REST
(login/register/rooms) and a hand-rolled STOMP-over-WebSocket connection (same `/ws/chat`
endpoint the web client uses via SockJS).

> **Make sure the backend is already running on `localhost:8080` before starting this client.**

```bash
cd javafx-client
mvn clean javafx:run
```

This uses the `javafx-maven-plugin` to launch the app directly without needing to manage
JavaFX SDK downloads yourself — Maven resolves the JavaFX modules for your OS automatically.

### Alternative: build a runnable shaded JAR

```bash
cd javafx-client
mvn clean package
java -jar target/chat-client-javafx-1.0.0.jar
```

> Note: running JavaFX apps from a plain `java -jar` can require extra `--module-path`/`--add-modules`
> flags depending on your JDK distribution. If you hit a `JavaFX runtime components are missing`
> error, prefer `mvn javafx:run`, or add the JavaFX SDK to your module path manually.

### Using the desktop client

Same flow as the web client: **Login/Register → Room List → Chat Room**. The default test
account (`testuser` / `password`) works here too. You can run the web client and the JavaFX
client side by side and chat between them in real time — they share the same backend, rooms,
and message history.

---

## 7. API Reference

### REST Endpoints

| Method | Endpoint | Description |
|--------|----------|-------------|
| POST | `/api/auth/register` | Register a new user → returns JWT |
| POST | `/api/auth/login` | Login → returns JWT |
| GET | `/api/auth/users` | List all registered users |
| GET | `/api/rooms` | List all active rooms (with member/online counts) |
| POST | `/api/rooms` | Create a new room (requires `Authorization: Bearer <token>`) |
| GET | `/api/rooms/{roomId}/messages` | Last 50 messages for a room |

### WebSocket (STOMP over `/ws/chat`)

| Destination | Direction | Purpose |
|-------------|-----------|---------|
| `/app/chat.join/{roomId}` | Client → Server | Join a room (triggers HISTORY, USER_JOINED, ONLINE_USERS) |
| `/app/chat.send/{roomId}` | Client → Server | Send a chat message |
| `/app/chat.leave/{roomId}` | Client → Server | Leave a room (triggers USER_LEFT, ONLINE_USERS) |
| `/topic/room/{roomId}` | Server → Client | Broadcast: chat messages + join/leave system messages |
| `/topic/room/{roomId}/users` | Server → Client | Broadcast: updated online users list |

---

## 8. Testing Checklist

- [x] User registration (valid + duplicate-username rejection)
- [x] User login (correct + incorrect credentials)
- [x] Room list loads after login, with live member/online counts
- [x] Joining a room loads chat history (last 50 messages)
- [x] Messages appear in real time for everyone in the room
- [x] Join/leave system messages appear automatically
- [x] Online user count updates live as people join/leave
- [x] Creating a new room works from both clients
- [x] Closing a tab / quitting the desktop app cleans up presence (`USER_LEFT` fires)
- [x] Passwords stored with BCrypt; JWT required for protected actions

---

## 9. Notes & Known Limitations (per PRD Out-of-Scope)

This build intentionally does **not** include (per the PRD's Out-of-Scope section):
end-to-end encryption, file/image sharing, voice/video calling, mobile apps, push
notifications, or 1-on-1 private messaging. All scope matches the MVP defined in
Document 1 (PRD) Section 1.4.

`spring.jpa.hibernate.ddl-auto=update` is used for convenience in this build; for a
production deployment you'd typically switch to a managed migration tool (Flyway/Liquibase)
and a fixed schema.
