<p align="center">
  <img src="readme-banner.jpg" alt="Buildathon 2026 by Studio1" width="100%" />
</p>

<h1 align="center">MistakeMap</h1>

<p align="center">An adaptive tutor that turns every wrong answer into targeted practice — for students preparing for JEE Advanced, ISI B.Stat, and similar exams.</p>

<p align="center">
  <img src="https://img.shields.io/badge/Buildathon-2026-2f8cff?style=flat-square" alt="Buildathon 2026" />
  <img src="https://img.shields.io/badge/Problem%20statement-PS--03-f26a1b?style=flat-square" alt="Problem statement" />
  <img src="https://img.shields.io/badge/Memory-Geniffy-17b26a?style=flat-square" alt="Built with Geniffy" />
</p>

<p align="center">
  <a href="#demo">Demo</a> ·
  <a href="#the-problem">Problem</a> ·
  <a href="#what-we-built">What we built</a> ·
  <a href="#how-geniffy-is-used">Geniffy</a> ·
  <a href="#run-it-locally">Run it</a> ·
  <a href="#team">Team</a>
</p>

---

## Demo

| | |
| --- | --- |
| Video (3 minutes) | <link> |
| Live app | [https://mistakemap-5mhn.onrender.com](https://mistakemap-5mhn.onrender.com) |
| Slides (PPTX) | [docs/slides.pptx](docs/slides.pptx) |
| Problem statement | PS-03 · Adaptive Tutoring from Past Mistakes ([all statements](https://www.buildathon.studio1hq.com/problem-statements)) |

---

## The problem

Students preparing for competitive exams repeat the same misconceptions across practice sessions. A wrong answer is recorded as a score, but the underlying misconception is not remembered, so teachers cannot target remediation and students keep making the same mistakes. MistakeMap closes that loop by confirming the misconception behind each wrong answer and generating student-only practice questions that teachers cannot see.

---

## What we built

MistakeMap is an adaptive tutor that remembers misconceptions and turns them into practice:

- **Confirmed misconceptions:** After an incorrect answer, the student confirms or corrects the proposed misconception key, which is stored as authoritative local data.
- **Weakness-based AI practice:** A student-only tab lists confirmed weaknesses and generates AI practice questions targeting those topics. These questions are `student_only` and hidden from teachers.
- **Mastery tracking:** Solving practice questions retires the weakness; repeated correct attempts transition the misconception to mastered.
- **Teacher analytics:** Read-only misconception analytics dashboard for teachers; student practice questions remain invisible to them.

---

## How Geniffy is used

| Step | What happens | Code |
| --- | --- | --- |
| Save | Confirmed misconceptions are persisted locally and mirrored to Geniffy memory with a bounded retry status | `backend/src/main/java/com/mistakemap/geniffy/GeniffyMemoryService.java` |
| Return | A later student session requests a memory briefing for their derived Geniffy space | `backend/src/main/java/com/mistakemap/geniffy/MemoryBriefingResponse.java` |
| Retrieve | `geniffyMemoryService.recall(student)` returns the briefing used as context for AI practice question generation | `backend/src/main/java/com/mistakemap/catalog/StudentPracticeService.java` |
| Continue | Practice questions target unmastered weaknesses, and solving them updates mastery state — the product improves because it remembers | `backend/src/main/java/com/mistakemap/catalog/StudentPracticeService.java` |

- **Spaces:** one shared project space per student; each user's memory kept separate
- **Data:** test or consented data only; "Forget me" supported via account deletion
- Geniffy integration is server-side Java only — no API key is exposed to the React frontend

---

## Impact

Students stop repeating the same mistakes: confirmed misconceptions become targeted, AI-generated practice questions that teachers cannot see, and each solved question retires a weakness. Teachers get read-only analytics on class-wide misconception patterns without exposing student practice data.

---

## How it works

![Architecture](docs/architecture.png)

Frontend (React/Vite) → Backend (Java 21, Spring Boot 4.2, PostgreSQL) → Geniffy REST API (server-side only). When a student answers incorrectly, the backend confirms a misconception, stores it locally and in Geniffy, and later uses `recall()` to generate AI practice questions on those weak topics.

---

## Project structure

```
.
├── README.md            # this file
├── readme-banner.jpg    # buildathon banner image
├── .env.example         # every key the app needs, no values
├── .gitignore           # includes .env
├── compose.yaml         # Docker Compose for local PostgreSQL
├── docs/
│   ├── slides.pptx      # the Buildathon presentation
│   └── architecture.png # one diagram of how it works
├── backend/
│   ├── Dockerfile       # backend container image
│   ├── src/main/java/com/mistakemap/
│   │   ├── ai/              # AI question generation (AiClient, AiQuestionService)
│   │   ├── catalog/         # Question entity, repository, StudentPracticeService/Controller
│   │   ├── geniffy/         # Geniffy memory client and services
│   │   ├── performance/     # Student misconception performance and mastery
│   │   └── auth/            # AppUser, roles, demo session
│   └── src/main/resources/db/migration/   # Flyway migrations (V15 adds student_only column)
├── frontend/
│   ├── src/
│   │   ├── App.jsx          # student workspace + Practise weaknesses tab
│   │   └── api/client.js    # API client (weaknesses, generate, mark solved)
│   └── ...
└── scripts/
```

---

## Run it locally

```bash
git clone <repo-url>
cd <project>
cp .env.example .env    # add GENIFFY_API_KEY and any other keys
```

**1. Start PostgreSQL (Docker):**
```bash
docker compose up -d
```
This starts Postgres on `localhost:5433` (as configured in `compose.yaml` and `.env.example`).

**2. Backend:**
```bash
cd backend
./mvnw spring-boot:run   # or mvn spring-boot:run
```
The API runs on `http://localhost:8080` by default (`SERVER_PORT` in `.env.example`).

**3. Frontend:**
```bash
cd frontend
npm install && npm run dev
```
The Vite dev server runs on `http://localhost:5173` and proxies `/api` to the backend.

**Optional: run the backend as a Docker container**
```bash
docker build -t mistakemap-backend ./backend
docker run --rm -p 8080:10000 --env-file .env \
  -e DB_URL=jdbc:postgresql://host.docker.internal:5433/mistakemap \
  mistakemap-backend
```
(On Linux, add `--add-host=host.docker.internal:host-gateway` if needed.)

Never commit `.env`. Keep `GENIFFY_API_KEY` and other secrets in server code only.

---

## Tech stack

| Layer | Choice |
| --- | --- |
| Frontend | React + Vite |
| Backend | Java 21, Spring Boot 4.2, Spring MVC, Spring Data JPA |
| Database | PostgreSQL with Flyway migrations |
| AI model | Gemini-compatible endpoint (AI_API_KEY) |
| Memory | Geniffy |
| Local infra | Docker / Docker Compose (PostgreSQL), backend Dockerfile |

---

## Team

| Name | Role | GitHub |
| --- | --- | --- |
| | | |

---

## Submission checklist

- [ ] The demo shows save, return, retrieve and continue
- [ ] Geniffy is used in the core flow, with links to the files above
- [ ] The 3-minute video and the slides (PDF) are linked
- [ ] `.env.example` is included and no keys are committed
- [ ] The developer feedback form is submitted

---

<p align="center">Built at <a href="https://www.buildathon.studio1hq.com">Buildathon 2026</a> by Studio1 · Memory by <a href="https://geniffy.com">Geniffy</a></p>