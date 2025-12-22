# VELLUM: Intelligent Secure Communication Ecosystem

![Status](https://img.shields.io/badge/Status-Active-success)
![Java](https://img.shields.io/badge/Java-JDK_25-orange)
![AI-Engine](https://img.shields.io/badge/AI_Engine-Ollama-blue)
![Award](https://img.shields.io/badge/Award-1st_Place_🏆-gold)

> **Winner of the Computer Networks (Security/Networking) Competition (Score: 84/100)**

## 📖 Overview
**Vellum** is a robust, multithreaded Java application designed to provide secure, real-time communication for local collaboration. It bridges the gap between human collaboration and artificial intelligence by integrating **Raw Socket Programming** and a local **Embedded AI Assistant**.

---

## ✨ Key Features

### 1. Real-Time Multithreaded Messaging ⚡
* **Architecture:** Built on a custom thread-safe Server-Client model using Java Sockets (TCP).
* **Zero Latency:** Handles multiple concurrent clients simultaneously for both **Global (Group)** and **Private (1-on-1)** chats.

### 2. Vellum AI Assistant 🤖
* **Integrated Intelligence:** A built-in LLM that interacts with users in real-time.
* **Context Awareness:** Maintains conversation memory and answers technical queries directly within the chat interface.

### 3. Advanced Privacy & Control 🔒
* **Delete for Me:** Removes messages from the local view and updates the database.
* **Delete for Everyone:** Implements a custom **"Revoke Protocol"** that broadcasts a delete command to all connected clients, instantly removing the message from everyone's screen.

### 4. Smart File Sharing 📂
* **Unlimited Transfer:** Uses **Binary Stream Processing** to transfer documents and images seamlessly.
* **No Size Limits:** Currently supports file transfers of any size.

### 5. Auto-Network Discovery 📡
* **One-Click Connect:** Eliminates manual IP entry. [cite_start]The client scans the local network using **UDP Packet Broadcasting** to automatically find the active Vellum Server.

### 6. Modern UI/UX 🎨
* **Dark Mode:** Sleek `#525252` palette designed for prolonged usage.
* **Dynamic Interface:** Custom-styled JavaFX alerts, neon-glow avatars, and responsive chat bubbles.

---
## 📸 Screenshots

| Login Screen | Global Chat |
|:---:|:---:|
| ![Login](resources/to/login-screenshot.png) | ![Global Chat](path/to/global-chat-screenshot.png) |
| *Secure Authentication* | *Real-time Group Messaging* |

| AI Assistant | Private Chat |
|:---:|:---:|
| ![AI Chat](path/to/ai-chat-screenshot.png) | ![Private Chat](path/to/private-chat-screenshot.png) |
| *Embedded Vellum AI* | *Secure 1-on-1 Messaging* |
---

## ⚙️ Prerequisites
Before running Vellum, ensure you have the following installed:

1.  **Java Development Kit (JDK) 25** (or compatible version).
2.  **MySQL Server** (for user data and chat logs).
3.  **Ollama** (Required for the AI Assistant).
    * *Vellum relies on Ollama to run the local LLM. Without this, the AI features will not work.*

---

## 🚀 Installation & Setup

### 1. Database Setup
* Ensure MySQL is running.
* Import the `vellum_db.sql` file (found in the `/database` directory) into your MySQL server.
* Update `src/DatabaseConnection.java` with your MySQL username and password.

### 2. AI Engine Setup (Ollama)
Vellum uses Ollama to power the AI assistant.
1.  **Download Ollama:** Get it from [ollama.com](https://ollama.com).
2.  **Pull the Model:** Open your terminal/command prompt and run the model used in Vellum (e.g., Llama3 or Mistral):
    ```bash
    ollama pull llama3
    ```
    *(Note: Check `AIChatController.java` to see exactly which model string is being called, e.g., "llama3" or "mistral").*
3.  **Start the Server:** Ensure Ollama is running in the background:
    ```bash
    ollama serve
    ```

### 3. Run the Application
1.  **Clone the Repository:**
    ```bash
    git clone https://github.com/Afnan-Hassan-Yousafzai/Distributed-Session-Oriented-Exchange-System.git
    ```
2.  **Start the Server:**
    * Navigate to `src/Network` and run `Server.java`.
    * *The server will start listening for client connections.*
3.  **Start the Client:**
    * Navigate to `src/Application` and run `Main.java`.
    * *You can launch multiple clients to test messaging.*

---

## 🛠️ Technical Stack
* **Language:** Java (JDK 25)
* **Frontend:** JavaFX with CSS (Dark Mode UI)
* **Backend:** Custom TCP/UDP Sockets
* **AI Backend:** Ollama API (Local LLM)
* **Database:** MySQL

---

## 👥 The Team
* **Afnan Hassan** - *Socket Programmer & Backend Lead*
* **Muhammad Noor Ul Eman** - *GUI Developer & Event Handler*
* **Muhammad Afzal Khan** - *AI & Database Developer*

---

## 🏆 Achievements
* **1st Place Winner** - Computer Networks Competition 2025.
* **Score:** 84/100 (Judged by 4 industry experts).
  
---
*Developed with ❤️ by the Vellum Team.*
## ⚠️ License & Usage
This project is **Proprietary Software**.
© 2025 Afnan Hassan , Muhammad Noor Ul Eman , Muhammad Afzal Khan. All Rights Reserved.

You are welcome to view the code for educational purposes or to evaluate my skills. However, you may **not** use, modify, or distribute this code for commercial or private projects without permission. 
See the [LICENSE](LICENSE) file for details.
