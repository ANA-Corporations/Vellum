# Vellum

**A JavaFX messaging system for local networks**  
First place · Computer Networks Competition 2025 · 84/100

Vellum separates chat and file transfer into two TCP connections. Clients discover a server on the LAN, connect through a JavaFX interface and can direct questions to a local Ollama model. The server initializes its own MySQL tables at startup.

## System map

```mermaid
flowchart TD
    A[JavaFX client] -->|UDP 2828| B[Network discovery]
    B --> C[Server address]
    C --> D[Chat · TCP 3939]
    C --> E[Files · TCP 2323]
    D --> F[Client handler]
    E --> F
    F --> G[MySQL]
    F -->|Vellum AI| H[Ollama on localhost]
```

| Read the code | Engineering question |
| --- | --- |
| [Network discovery](src/Network/NetworkDiscoveryManager.java) | How does a client locate the server? |
| [Server](src/Network/Server.java) and [client handler](src/Network/ClientHandler.java) | How are the two sockets accepted and dispatched? |
| [File handler](src/Network/FileHandler.java) | How does the transfer report progress? |
| [Database manager](src/Network/DatabaseManager.java) | Which tables are created on startup? |
| [Ollama service](src/Network/OllamaService.java) | Where are model requests sent? |
| [Application entry](src/Application/Main.java) | How does the JavaFX login view load? |

## Evaluation setup

Use a trusted, isolated network, a JDK 25 development environment, JavaFX, MySQL and the dependencies listed in [pom.xml](pom.xml). Use test accounts and disposable messages.

1. Configure a local MySQL instance on port 3306. Review the connection settings before launch. The database initializer creates the schema and tables. No separate SQL dump is included.
2. For AI chat, start Ollama and run `ollama pull llama3.2:3b`. The service expects the local chat endpoint on port 11434.
3. Inspect the source layout in your IDE. Configure the application and network sources, keep the FXML and CSS resources accessible and launch `src/Network/Server.java` before `src/Application/Main.java`.

**Build caveat.** The Maven launcher refers to `com.Vellum/com.Vellum.Main`, while the checked-in entry point is in `src/Application` with no corresponding package declaration. Verify the source roots and launch configuration before expecting a one-command Maven build.

## What to test

Exchange a short message, transfer a small test file and compare the received bytes. Try two clients joining at nearly the same time. The server accepts chat and file connections in sequence, so pairing and reconnect behavior deserve explicit tests. Do not assume end-to-end encryption from the use of sockets.

## Team and usage

| Contributor | Responsibility |
| --- | --- |
| [Afnan Hassan](https://github.com/Afnan-Hassan-Yousafzai) | Socket programming and backend lead |
| Muhammad Noor Ul Eman | GUI development and event handling |
| Muhammad Afzal Khan | AI and database development |

Copyright © 2025 Afnan Hassan, Muhammad Noor Ul Eman and Muhammad Afzal Khan. All rights reserved. The [existing license](LICENSE) permits educational and evaluation use under its stated conditions.
