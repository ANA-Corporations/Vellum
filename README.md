# VELLUM: Intelligent Secure Communication Ecosystem

![Status](https://img.shields.io/badge/Status-Active-success)
![Java](https://img.shields.io/badge/Java-JDK_25-orange)
![License](https://img.shields.io/badge/License-MIT-blue)
![Award](https://img.shields.io/badge/Award-1st_Place_🏆-gold)

> **Winner of the Computer Networks (Security/Networking) Competition (Score: 84/100)**

## 📖 Overview
[cite_start]**Vellum** is a robust, multithreaded Java application designed to provide secure, real-time communication for local collaboration environments[cite: 5]. [cite_start]Unlike traditional chat apps, Vellum integrates **Raw Socket Programming**, **Binary Streams**, and an **Embedded AI Assistant** to create a seamless ecosystem[cite: 6].

It bridges the gap between human collaboration and artificial intelligence, ensuring zero latency and high security without relying on third-party cloud servers.

---

## ✨ Key Features

### 1. Real-Time Multithreaded Messaging ⚡
* [cite_start]**Architecture:** Built on a custom thread-safe Server-Client model using Java Sockets (TCP)[cite: 9, 11].
* [cite_start]**Zero Latency:** Handles multiple concurrent clients simultaneously for both **Global (Group)** and **Private (1-on-1)** chats[cite: 10].

### 2. Vellum AI Assistant 🤖
* [cite_start]**Integrated Intelligence:** A built-in LLM that interacts with users in real-time[cite: 19].
* [cite_start]**Context Awareness:** Maintains conversation memory and answers technical queries directly within the chat interface[cite: 20].

### 3. Advanced Privacy & Control 🔒
* [cite_start]**Delete for Me:** Removes messages from the local view and updates the database[cite: 24].
* [cite_start]**Delete for Everyone:** Implements a custom **"Revoke Protocol"** that broadcasts a delete command to all connected clients, instantly removing the message from everyone's screen[cite: 25].

### 4. Smart File Sharing 📂
* [cite_start]**Unlimited Transfer:** Uses **Binary Stream Processing** to transfer documents and images seamlessly[cite: 13, 15].
* [cite_start]**No Size Limits:** Currently supports file transfers of any size[cite: 16].

### 5. Auto-Network Discovery 📡
* **One-Click Connect:** Eliminates manual IP entry. [cite_start]The client scans the local network using **UDP Packet Broadcasting** to automatically find the active Vellum Server[cite: 27, 28].

### 6. Modern UI/UX 🎨
* [cite_start]**Dark Mode:** Sleek `#525252` palette designed for prolonged usage[cite: 32].
* [cite_start]**Dynamic Interface:** Custom-styled JavaFX alerts, neon-glow avatars, and responsive chat bubbles[cite: 33, 34].

---

## 📸 Screenshots

| Login Screen | Global Chat |
|:---:|:---:|
| ![Login](path/to/login-screenshot.png) | ![Global Chat](path/to/global-chat-screenshot.png) |
| *Secure Authentication* | *Real-time Group Messaging* |

| AI Assistant | Private Chat |
|:---:|:---:|
| ![AI Chat](path/to/ai-chat-screenshot.png) | ![Private Chat](path/to/private-chat-screenshot.png) |
| *Embedded Vellum AI* | *Secure 1-on-1 Messaging* |

---

## 🛠️ Technical Stack
* [cite_start]**Language:** Java (JDK 25) [cite: 36]
* [cite_start]**Frontend:** JavaFX with CSS [cite: 37]
* [cite_start]**Backend:** Custom Socket Server (TCP/UDP) [cite: 38]
* [cite_start]**Database:** MySQL (File-based storage) [cite: 39]
* [cite_start]**Architecture:** Client-Server Model [cite: 40]

---

## 🚀 Installation & Setup

1.  **Clone the Repository**
    ```bash
    git clone [https://github.com/yourusername/vellum.git](https://github.com/yourusername/vellum.git)
    ```
2.  **Database Setup**
    * Import the `vellum_db.sql` file provided in the `/database` folder into your MySQL server.
    * Update the `DatabaseConnection.java` file with your credentials.
3.  **Run the Server**
    * Navigate to `src/Server` and run `ServerMain.java`.
4.  **Run the Client**
    * Navigate to `src/Client` and run `ClientMain.java`.
    * *Note: You can run multiple instances of the client to test messaging.*

---

## 👥 The Team
Vellum was brought to life by a dedicated team of student developers:

* [cite_start]**Afnan Hassan** - *Socket Programmer & Backend Lead* [cite: 42, 44]
* [cite_start]**Muhammad Noor Ul Eman** - *GUI Developer & Event Handler* [cite: 45, 47]
* [cite_start]**Muhammad Afzal Khan** - *AI & Database Developer* [cite: 48, 50]

---

## 🏆 Achievements
* **1st Place Winner** - Computer Networks Competition 2025.
* **Score:** 84/100 (Judged by 4 industry experts).

---
*Developed with ❤️ by the Vellum Team.*
