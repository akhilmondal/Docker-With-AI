# Docker With AI: Spring Boot developer ke liye Docker, scratch se production tak

> **Kiske liye:** Java/Spring Boot backend developer jisne servers pe `pm2` / `nohup java -jar` chalaya hai, par Docker kabhi nahi.
> **Kya milega:** ek real multi-service stack ko containerize, run, debug, aur VPS pe deploy kar paoge. Saath mein **interview ke liye har zaroori command aur concept**.
> **Kya nahi milega:** Kubernetes, Swarm, Docker internals ka poora itihaas. Sirf utna jitna developer ko roz chahiye.

Har lesson ka format same hai:

1. **Concept**: 3-5 lines.
2. **Kyun zaroori hai**: ek real production problem.
3. **Steps**: commands + expected output. **Khud type karo**, copy-paste mat karo (muscle memory).
4. **Jaan-boojhke todo**: cheez tod ke dekho, kyunki interview mein "kya hoga agar..." yahi se aata hai.
5. **Interview questions**: pehle khud jawab do, phir `▶ Answer` khol ke match karo.

### Repo mein kya pehle se ready hai

Saari files ban chuki hain aur poora stack ek baar end-to-end test ho chuka hai. Tumhara kaam: **README padho, har command khud chalao, output expected se match karo.** Jahan "Predict karo" likha hai, wahan file kholne se pehle andaza lagao.

| File | Lesson |
|---|---|
| `akm-service-center/`, `akm-ride-service/` (code + `mvnw`) | 0 |
| `*/Dockerfile.naive` + `*/Dockerfile.naive.dockerignore` | 2 |
| `*/Dockerfile`, `*/.dockerignore` | 3 |
| `compose.yaml`, `.env.example` | 7 |
| `nginx/default.conf`, `compose.prod.yaml` | 8 |
| `.github/workflows/docker.yml` | 9 |
| `PROGRESS.md` | Har lesson ke baad tick karo |

> **Windows + Git Bash users, pehle yeh karo:** Git Bash `/app`, `/etc/resolv.conf` jaise Linux paths ko `C:/Program Files/Git/app` bana deta hai, aur `docker run ... ls /app` jaise commands toot jaate hain. Ek baar chalao:
> ```bash
> echo 'export MSYS_NO_PATHCONV=1' >> ~/.bashrc && source ~/.bashrc
> ```
> PowerShell ya WSL terminal use kar rahe ho toh iski zaroorat nahi.

---

## Table of contents

- [Project: AKM Touring](#project-akm-touring)
- [Lesson 0: Setup](#lesson-0-setup)
- [Lesson 1: Mental model aur container lifecycle](#lesson-1-mental-model-aur-container-lifecycle)
- [Lesson 2: Pehla Dockerfile (naive)](#lesson-2-pehla-dockerfile-naive)
- [Lesson 3: Production-grade Dockerfile](#lesson-3-production-grade-dockerfile)
- [Lesson 4: Networking](#lesson-4-networking)
- [Lesson 5: Volumes aur data persistence](#lesson-5-volumes-aur-data-persistence)
- [Lesson 6: Config, env vars aur secrets](#lesson-6-config-env-vars-aur-secrets)
- [Lesson 7: Docker Compose (poora stack)](#lesson-7-docker-compose-poora-stack)
- [Lesson 8: Production](#lesson-8-production)
- [Lesson 9: CI/CD with GitHub Actions](#lesson-9-cicd-with-github-actions)
- [Debugging playbook](#debugging-playbook)
- [Command cheat sheet (sab ek jagah)](#command-cheat-sheet-sab-ek-jagah)
- [Top interview Q&A (SDE2 depth)](#top-interview-qa-sde2-depth)
- [Windows gotchas](#windows-gotchas)
- [Resume bullet](#resume-bullet)

---

## Project: AKM Touring

AKM ek fictional bike company hai. Uska touring backend:

| Service | Tech | Port | Kaam |
|---|---|---|---|
| `akm-ride-service` | Spring Boot + MongoDB | 8081 | Rides start karna, list karna |
| `akm-service-center` | Spring Boot + JPA + PostgreSQL | 8082 | Bike service history, "servicing overdue?" check |
| `redis` | Redis | 6379 | Overdue-check ka cache (Lesson 7) |
| `nginx` | Nginx | 80 | Reverse proxy, bahar se sirf yahi dikhta hai (Lesson 8) |

Ride start karne se pehle `ride-service` REST call karke `service-center` se poochta hai: *"is bike ki servicing overdue toh nahi?"* Overdue hai toh ride reject (HTTP 409).

```mermaid
flowchart LR
  C[Client / curl] --> N[nginx :80]
  N -->|/api/rides| R[akm-ride-service :8081]
  N -->|/api/service| S[akm-service-center :8082]
  R -->|GET /api/service/BIKE/overdue| S
  R --> M[(MongoDB)]
  R --> RD[(Redis)]
  S --> P[(PostgreSQL)]
```

Final folder structure:

```
Docker-With-AI/
├── README.md
├── CLAUDE.md                 # AI coach ke rules
├── PROGRESS.md               # har lesson ke baad update
├── compose.yaml              # dev stack
├── compose.prod.yaml         # prod overrides
├── .env.example              # .env ka template (.env khud git mein NAHI jaata)
├── nginx/default.conf
├── akm-ride-service/         # Dockerfile, .dockerignore, pom.xml, src/
├── akm-service-center/       # Dockerfile, .dockerignore, pom.xml, src/
└── .github/workflows/docker.yml
```

**Rules jo poore course mein follow honge:**
- `latest` tag kabhi nahi. Har image ka version pin karo (`postgres:16.4-alpine`, `akm-ride-service:0.2.0`).
- `sudo docker` nahi. User ko `docker` group mein daalo (Linux) ya Docker Desktop use karo.
- Config hamesha `${ENV_VAR:default}` pattern mein, taaki same jar har environment mein chale.

---

## Lesson 0: Setup

**Concept:** Docker Desktop (Windows/Mac) ek chhota Linux VM chalata hai jismein Docker Engine (daemon) chalta hai. Tumhara `docker` CLI sirf ek client hai jo us daemon ko API call bhejta hai.

### Step 1: Tools check karo

```bash
docker version
docker compose version
java -version
git --version
```

Expected (versions alag ho sakte hain):

```
Client:  Version: 29.x ...
Server:  Docker Engine ... Version: 29.x      <- "Server" section dikhna zaroori hai
Docker Compose version v2.x / v5.x
openjdk version "21..." (ya 25)
git version 2.x
```

> Agar `Server` section mein error aaye (`Cannot connect to the Docker daemon`), Docker Desktop start nahi hua hai. CLI chal raha hai, daemon nahi. Yeh **client-server** model ka pehla sabak hai.

```bash
docker run --rm hello-world
```

Expected: `Hello from Docker!` aur 4 steps ki list: client → daemon → image pull → container run → output. Ise dhyan se padho, poora Docker model isi mein hai.

### Step 2: Dono Spring Boot projects generate karo

> ✅ **Is repo mein ho chuka hai.** Dobara mat chalao, warna files overwrite ho jayengi. Naye project ke liye reference hai.

```bash
curl https://start.spring.io/starter.tgz \
  -d type=maven-project -d javaVersion=21 \
  -d groupId=com.akm -d artifactId=akm-service-center \
  -d packageName=com.akm.servicecenter \
  -d dependencies=web,data-jpa,postgresql,actuator \
  -d baseDir=akm-service-center | tar -xzf -

curl https://start.spring.io/starter.tgz \
  -d type=maven-project -d javaVersion=21 \
  -d groupId=com.akm -d artifactId=akm-ride-service \
  -d packageName=com.akm.ride \
  -d dependencies=web,data-mongodb,actuator \
  -d baseDir=akm-ride-service | tar -xzf -
```

> Windows Git Bash pe `tar: Ignoring unknown extended header keyword` warnings aayengi. Harmless hain.

### Step 3: Minimal app code

> ✅ **Repo mein ready hai.** App code focus nahi hai. Ek baar nazar daal lo, taaki pata ho ki kaunsa env var kis property ko control karta hai.

<details>
<summary><b>akm-service-center</b>: entity, repository, controller, properties</summary>

`src/main/java/com/akm/servicecenter/ServiceRecord.java`

```java
package com.akm.servicecenter;

import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
public class ServiceRecord {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public String bikeNumber;
    public String centerName;
    public LocalDate serviceDate;   // practice ke liye public fields, getters ki zaroorat nahi
}
```

`src/main/java/com/akm/servicecenter/ServiceRecordRepository.java`

```java
package com.akm.servicecenter;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface ServiceRecordRepository extends JpaRepository<ServiceRecord, Long> {
    Optional<ServiceRecord> findTopByBikeNumberOrderByServiceDateDesc(String bikeNumber);
}
```

`src/main/java/com/akm/servicecenter/ServiceController.java`

```java
package com.akm.servicecenter;

import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/service")
class ServiceController {
    private final ServiceRecordRepository repo;
    ServiceController(ServiceRecordRepository repo) { this.repo = repo; }

    @PostMapping("/records")
    ServiceRecord add(@RequestBody ServiceRecord r) { return repo.save(r); }

    @GetMapping("/records")
    List<ServiceRecord> all() { return repo.findAll(); }

    // 180 din se purani servicing (ya koi record nahi) = overdue
    @GetMapping("/{bikeNumber}/overdue")
    Map<String, Object> overdue(@PathVariable String bikeNumber) {
        boolean overdue = repo.findTopByBikeNumberOrderByServiceDateDesc(bikeNumber)
                .map(r -> r.serviceDate.isBefore(LocalDate.now().minusDays(180)))
                .orElse(true);
        return Map.of("bikeNumber", bikeNumber, "overdue", overdue);
    }
}
```

`src/main/resources/application.properties`

```properties
spring.application.name=akm-service-center
server.port=${SERVER_PORT:8082}
spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/akm_service}
spring.datasource.username=${DB_USER:akm}
spring.datasource.password=${DB_PASSWORD:akm_local_pw}
spring.jpa.hibernate.ddl-auto=update
management.endpoints.web.exposure.include=health,info
```
</details>

<details>
<summary><b>akm-ride-service</b>: document, repository, client, controller, properties</summary>

`src/main/java/com/akm/ride/Ride.java`

```java
package com.akm.ride;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("rides")
public record Ride(@Id String id, String bikeNumber, String riderName, String route, String status) {}
```

`src/main/java/com/akm/ride/RideRepository.java`

```java
package com.akm.ride;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface RideRepository extends MongoRepository<Ride, String> {}
```

`src/main/java/com/akm/ride/ServiceCenterClient.java`

```java
package com.akm.ride;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import java.util.Map;

@Component
public class ServiceCenterClient {
    private final RestClient rest;

    ServiceCenterClient(@Value("${akm.service-center.url}") String baseUrl) {
        this.rest = RestClient.create(baseUrl);
    }

    public boolean isOverdue(String bikeNumber) {
        Map<?, ?> res = rest.get().uri("/api/service/{bike}/overdue", bikeNumber)
                .retrieve().body(Map.class);
        return Boolean.TRUE.equals(res.get("overdue"));
    }
}
```

`src/main/java/com/akm/ride/RideController.java`

```java
package com.akm.ride;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/rides")
class RideController {
    private final RideRepository repo;
    private final ServiceCenterClient serviceCenter;

    RideController(RideRepository repo, ServiceCenterClient serviceCenter) {
        this.repo = repo;
        this.serviceCenter = serviceCenter;
    }

    @PostMapping
    ResponseEntity<?> start(@RequestBody Ride ride) {
        if (serviceCenter.isOverdue(ride.bikeNumber())) {
            return ResponseEntity.status(409)
                    .body(Map.of("error", "Servicing overdue for " + ride.bikeNumber()));
        }
        return ResponseEntity.ok(repo.save(
                new Ride(null, ride.bikeNumber(), ride.riderName(), ride.route(), "STARTED")));
    }

    @GetMapping
    List<Ride> all() { return repo.findAll(); }
}
```

`src/main/resources/application.properties`

```properties
spring.application.name=akm-ride-service
server.port=${SERVER_PORT:8081}
# Spring Boot 4.x: spring.mongodb.uri  |  Boot 3.x: spring.data.mongodb.uri
spring.mongodb.uri=${MONGODB_URI:mongodb://localhost:27017/akm_rides}
akm.service-center.url=${SERVICE_CENTER_URL:http://localhost:8082}
management.endpoints.web.exposure.include=health,info
```
</details>

### Step 4: Build check

```bash
cd akm-service-center && ./mvnw -q package -DskipTests && ls target/*.jar && cd ..
cd akm-ride-service   && ./mvnw -q package -DskipTests && ls target/*.jar && cd ..
```

Expected: `target/akm-service-center-0.0.1-SNAPSHOT.jar` aur `target/akm-ride-service-0.0.1-SNAPSHOT.jar`.

> Apps abhi run nahi karenge, kyunki MongoDB aur PostgreSQL chahiye. Unhe locally install **nahi** karenge. Lesson 1 mein Docker se chalayenge. Docker ka pehla real fayda yahi hai.

---

## Lesson 1: Mental model aur container lifecycle

**Concept:**
- **Image** = read-only template (class). Layers ka stack: OS files + JRE + tumhara jar.
- **Container** = image ka running instance (object) + ek patla writable layer upar.
- **Registry** = images ka store (Docker Hub, GHCR, ECR). `pull` / `push`.
- Container **VM nahi hai**. Yeh host kernel pe chalne wala ek normal Linux process hai jise:
  - **Namespaces** alag duniya dikhate hain (pid, net, mnt, uts, ipc, user). Process sochta hai woh PID 1 hai aur uska apna network hai.
  - **cgroups** limit karte hain kitni CPU/memory use kar sakta hai.

**Kyun zaroori hai:** Server pe Postgres 14 chal raha hai, naye project ko 16 chahiye, aur dono ek saath install nahi ho sakte. Ya "mere laptop pe chal raha tha" wali problem: prod pe alag JDK ya alag libssl. Container mein app **apni dependencies ke saath** ship hota hai.

| | VM | Container |
|---|---|---|
| Kernel | Apna guest kernel | Host ka kernel share |
| Boot time | Minutes | Milliseconds se seconds |
| Size | GBs | MBs |
| Isolation | Strong (hypervisor) | Process-level (namespaces) |

**pm2 → Docker mapping:**

| pm2 / nohup | Docker |
|---|---|
| `pm2 start app.jar` / `nohup java -jar &` | `docker run -d` |
| `pm2 list` | `docker ps` |
| `pm2 logs app` | `docker logs -f <c>` |
| `pm2 stop` / `pm2 restart` | `docker stop` / `docker restart` |
| `pm2 delete` | `docker rm` |
| `pm2 monit` | `docker stats` |
| `pm2 startup` (reboot pe auto-start) | `--restart unless-stopped` |
| `ecosystem.config.js` | `compose.yaml` |
| SSH karke server pe ghusna | `docker exec -it <c> sh` |

### Step 1: Pehla real container: MongoDB

```bash
docker pull mongo:7.0.14
docker images
docker run -d --name akm-mongo -p 27017:27017 mongo:7.0.14
docker ps
```

Expected `docker ps`:

```
CONTAINER ID   IMAGE          COMMAND                  CREATED         STATUS         PORTS                      NAMES
a1b2c3d4e5f6   mongo:7.0.14   "docker-entrypoint.s…"   5 seconds ago   Up 4 seconds   0.0.0.0:27017->27017/tcp   akm-mongo
```

Flags:
- `-d`: detached (background), jaise `nohup ... &`
- `--name`: naam do, warna Docker random naam dega (`angry_turing`)
- `-p HOST:CONTAINER`: host ka port 27017 container ke 27017 pe forward

### Step 2: PostgreSQL

```bash
docker run -d --name akm-postgres \
  -e POSTGRES_DB=akm_service \
  -e POSTGRES_USER=akm \
  -e POSTGRES_PASSWORD=akm_local_pw \
  -p 5432:5432 \
  postgres:16.4-alpine
```

`-e` se environment variable jaata hai. Postgres image pehli startup pe in vars se DB aur user banata hai.

### Step 3: Lifecycle commands (har ek chalao)

```bash
docker logs akm-postgres                 # poore logs
docker logs -f --tail 20 akm-postgres    # last 20 lines + follow (Ctrl+C se bahar)
docker exec -it akm-postgres psql -U akm -d akm_service   # container ke andar psql
#   \dt  -> tables   \q -> exit
docker exec -it akm-mongo mongosh        # mongo shell; exit se bahar
docker exec akm-postgres ps aux          # container ke andar processes. Sirf postgres dikhega (PID namespace)
docker top akm-postgres                  # wahi processes, host ke nazariye se
docker stats --no-stream                 # CPU / memory usage
docker inspect akm-postgres              # poora JSON: IP, env, mounts, state
docker inspect -f '{{.State.Status}} {{.NetworkSettings.IPAddress}}' akm-postgres
docker stop akm-postgres                 # SIGTERM, 10s baad SIGKILL
docker ps                                # gayab
docker ps -a                             # Exited (0) dikhega. Container delete NAHI hua
docker start akm-postgres                # wapas chalu, data intact
docker restart akm-postgres
```

Container states: `created → running → paused → exited → removed`. **`stop` ≠ `rm`**. Stopped container ka writable layer abhi bhi disk pe hai.

### Step 4: Apps locally chalao (DBs containers mein)

```bash
# Terminal 1
cd akm-service-center && ./mvnw spring-boot:run
# Terminal 2
cd akm-ride-service && ./mvnw spring-boot:run
# Terminal 3: test
curl -X POST localhost:8082/api/service/records -H 'Content-Type: application/json' \
  -d '{"bikeNumber":"WB-01-AKM-1","centerName":"Kolkata Central","serviceDate":"2026-11-20"}'
curl -X POST localhost:8081/api/rides -H 'Content-Type: application/json' \
  -d '{"bikeNumber":"WB-01-AKM-1","riderName":"Akhil","route":"Kolkata-Darjeeling"}'
curl -X POST localhost:8081/api/rides -H 'Content-Type: application/json' \
  -d '{"bikeNumber":"WB-99-OLD","riderName":"Rahul","route":"Kolkata-Puri"}'
curl localhost:8081/api/rides
```

Expected: pehli ride `"status":"STARTED"`. Doosri `409` + `Servicing overdue for WB-99-OLD` (koi record nahi). `localhost:27017` aur `localhost:5432` pe app connect hua kyunki `-p` ne container ports host pe publish kiye hain.

### Jaan-boojhke todo: data loss

```bash
docker rm -f akm-mongo                                          # force: stop + remove
docker run -d --name akm-mongo -p 27017:27017 mongo:7.0.14      # naya container
curl localhost:8081/api/rides                                   # []  <- rides gayab!
```

**Kyun?** Data container ke writable layer mein tha. `rm` = layer delete. **Container disposable hai, data nahi hona chahiye.** Fix Lesson 5 (volumes) mein.

### Interview questions

<details><summary>Q1. Image aur container mein kya fark hai?</summary>

Image read-only, layered template hai (class). Container us image ka running instance hai (object), jismein upar ek writable layer add hoti hai. Ek image se kai containers chal sakte hain, aur sab same read-only layers share karte hain.
</details>

<details><summary>Q2. Container VM se kaise alag hai? Isolation kaun deta hai?</summary>

Container host kernel share karta hai. Woh ek normal process hai jise **namespaces** (pid, net, mnt, uts, ipc, user) se alag view milta hai aur **cgroups** se resource limits. VM ka apna kernel hota hai hypervisor ke upar. Isliye container fast aur halka hai, par isolation VM se kamzor hai (kernel exploit = sab containers affected).
</details>

<details><summary>Q3. <code>docker stop</code> aur <code>docker kill</code> mein fark?</summary>

`stop` pehle **SIGTERM** bhejta hai, grace period (default 10s, `-t` se badlo) ke baad **SIGKILL**. `kill` seedha SIGKILL (ya `--signal` se jo do). Spring Boot SIGTERM pe graceful shutdown karta hai: in-flight requests complete, DB connections close. SIGKILL pe kuch nahi hota.
</details>

---

## Lesson 2: Pehla Dockerfile (naive)

**Concept:** `Dockerfile` = image banane ki recipe. Har instruction (`FROM`, `COPY`, `RUN`) ek **layer** banati hai. `docker build` current folder (**build context**) daemon ko bhejta hai aur recipe chalata hai.

**Kyun zaroori hai:** Abhi tum server pe jar `scp` karte ho aur ummeed karte ho ki wahan sahi JDK installed hai. Image mein JRE + jar ek saath pack hote hain, isliye jo test kiya wahi prod pe chalega.

> **Predict karo:** Ek pre-built jar ko chalane ke liye minimum kitni lines chahiye? Andaza lagao, phir `akm-service-center/Dockerfile.naive` kholo.

`akm-service-center/Dockerfile.naive`

```dockerfile
FROM eclipse-temurin:21-jdk-noble
COPY target/*.jar app.jar
EXPOSE 8082
ENTRYPOINT ["java", "-jar", "/app.jar"]
```

| Line | Matlab |
|---|---|
| `FROM` | Base image: Ubuntu 24.04 (noble) + JDK 21. Har Dockerfile `FROM` se shuru hota hai |
| `COPY` | Build context se `target/*.jar` ko image ke `/app.jar` pe copy |
| `EXPOSE` | **Sirf documentation.** Koi port publish nahi karta. Publish `-p` karta hai |
| `ENTRYPOINT` | Container start hone pe yeh process chalega. **Exec form** (JSON array) mein, taaki java PID 1 bane aur SIGTERM seedha use mile |

```bash
cd akm-service-center
./mvnw -q package -DskipTests
docker build -f Dockerfile.naive -t akm-service-center:0.1.0-naive .
docker images akm-service-center
docker history akm-service-center:0.1.0-naive
```

`-t name:tag` image ko naam deta hai. Aakhri `.` = build context.

> **Dekho:** folder mein `Dockerfile.naive.dockerignore` bhi hai. Lesson 3 ka `.dockerignore` `target/` ko context se bahar rakhta hai, toh naive build ko jar milta hi nahi (`lstat /target: no such file or directory`). BuildKit `<Dockerfile-naam>.dockerignore` ko us Dockerfile ke liye priority deta hai. Ek folder, do Dockerfiles, do alag ignore rules. Test: is file ko temporarily rename karke build chalao aur error dekho. `docker history` har layer aur uska size dikhata hai. Note karo ki JDK layer sabse bhaari hai.

### Jaan-boojhke todo: `localhost` ka jaal

> Pehle Lesson 1 wale local apps (`./mvnw spring-boot:run`) Ctrl+C se band karo, warna `port is already allocated` aayega.

```bash
docker run --rm --name sc -p 8082:8082 akm-service-center:0.1.0-naive
```

Expected: crash.

```
Connection to localhost:5432 refused ...
APPLICATION FAILED TO START
```

**Kyun?** Container ka apna network namespace hai. **Container ke andar `localhost` = container khud**, tumhara laptop nahi. Postgres wahan nahi hai.

Temporary fix (sirf Docker Desktop pe; asli fix Lesson 4 mein):

```bash
docker run --rm --name sc -p 8082:8082 \
  -e DB_URL=jdbc:postgresql://host.docker.internal:5432/akm_service \
  akm-service-center:0.1.0-naive
# doosre terminal se:
curl localhost:8082/actuator/health      # {"status":"UP"}
# phir pehle terminal mein Ctrl+C (container --rm ki wajah se khud delete ho jayega)
```

`host.docker.internal` = container ke andar se host machine ka address. Docker Desktop pe built-in hai; Linux pe `--add-host=host.docker.internal:host-gateway` chahiye.

**Is naive approach ki problems** (Lesson 3 inhe fix karega):
1. Jar host pe build hota hai, toh host ka JDK/Maven version matter karta hai. "Works on my machine" wapas aa gaya.
2. Runtime pe **JDK** chahiye hi nahi, sirf **JRE** chahiye. Image bekaar mein bhaari hai.
3. Container **root** user se chal raha hai.
4. Har code change pe poora jar (sab dependencies samet) ek naya layer ban jaata hai.

### Interview questions

<details><summary>Q1. <code>EXPOSE</code> port publish karta hai kya?</summary>

Nahi. `EXPOSE` sirf metadata/documentation hai. Port host pe `-p host:container` (ya `-P`, jo saare EXPOSEd ports random host ports pe daal deta hai) se publish hota hai. Container-to-container communication ke liye publish ki zaroorat hi nahi; same network pe container port seedha reachable hai.
</details>

<details><summary>Q2. <code>CMD</code> vs <code>ENTRYPOINT</code>?</summary>

`ENTRYPOINT` = fixed executable. `CMD` = default arguments (ya default command agar ENTRYPOINT nahi hai). `docker run image ARGS` CMD ko override karta hai, ENTRYPOINT ko nahi (uske liye `--entrypoint`). Common pattern: `ENTRYPOINT ["java","-jar","app.jar"]` + `CMD ["--spring.profiles.active=prod"]`.
</details>

<details><summary>Q3. Exec form vs shell form, aur PID 1 kyun matter karta hai?</summary>

Shell form `ENTRYPOINT java -jar app.jar` asal mein `/bin/sh -c "java -jar app.jar"` chalata hai, toh **sh PID 1 ban sakta hai aur SIGTERM java tak forward nahi hota**. Nateeja: `docker stop` 10 sec wait karta hai, phir SIGKILL. Graceful shutdown nahi hota, requests beech mein toot jaati hain. Exec form `["java","-jar","app.jar"]` mein java khud PID 1 hai aur signal seedha use milta hai. Zombie process reaping chahiye toh `docker run --init` (tini).
</details>

---

## Lesson 3: Production-grade Dockerfile

**Concept:**
- **Multi-stage build:** ek stage mein JDK + Maven se build, doosre stage mein sirf JRE + output. Final image mein build tools nahi jaate.
- **Layer caching:** Docker har instruction ka cache rakhta hai. Koi layer badli toh **uske baad ki saari layers** dobara banti hain. Isliye jo kam badalta hai (pom.xml / dependencies) woh pehle, aur jo zyada badalta hai (src) woh baad mein.
- **Spring Boot layered jar:** fat jar ko `dependencies / spring-boot-loader / snapshot-dependencies / application` layers mein todta hai. Code change pe sirf `application` layer (KBs) badalti hai, 60MB dependencies wali nahi.

**Kyun zaroori hai:** Har deploy pe 400MB image push/pull karna, aur CI mein har build pe 5 minute dependency download. Bandwidth, time, aur registry storage sab barbaad. Root container ek exploit ke baad host pe zyada nuksaan kar sakta hai.

> **Predict karo:** Kitne stages? `pom.xml` aur `src` kis order mein copy honge? Final image mein `mvnw` hona chahiye ya nahi?

### `.dockerignore`

Build context se faltu cheezein bahar rakhta hai. Isse build fast hota hai aur secrets galti se image mein nahi jaate.

`akm-service-center/.dockerignore`

```
target/
.git/
.idea/
*.iml
.vscode/
.env
*.md
```

### Multi-stage Dockerfile

`akm-service-center/Dockerfile`

```dockerfile
# syntax=docker/dockerfile:1

# ---------- Stage 1: build ----------
FROM eclipse-temurin:21-jdk-noble AS build
WORKDIR /workspace

# 1) Sirf build descriptors. Yeh layer tabhi rebuild hogi jab pom.xml badlega
COPY mvnw .
COPY .mvn .mvn
COPY pom.xml .
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline

# 2) Ab source. Code change pe sirf yahan se neeche rebuild
COPY src src
RUN ./mvnw -B -q package -DskipTests \
 && mv target/*.jar app.jar \
 && java -Djarmode=tools -jar app.jar extract --layers --destination extracted

# ---------- Stage 2: runtime ----------
FROM eclipse-temurin:21-jre-noble
RUN groupadd --system akm && useradd --system --gid akm --no-create-home akm
WORKDIR /app

# Kam badalne wali layer pehle, zyada badalne wali baad mein
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./

USER akm
EXPOSE 8082
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75.0"
ENTRYPOINT ["java", "-jar", "app.jar"]
```

Line by line:

| Line | Kyun |
|---|---|
| `# syntax=docker/dockerfile:1` | Latest stable Dockerfile syntax / BuildKit features enable karta hai |
| `AS build` | Stage ka naam, taaki baad mein `--from=build` se files le sakein |
| `WORKDIR` | `cd` + folder create. `RUN cd` mat likho, woh agli line pe kaam nahi karta |
| `COPY pom.xml` pehle | **Dependency caching ka core trick.** Sirf Java code badla toh `dependency:go-offline` layer `CACHED` rahegi |
| `-B -q` | Maven batch mode (no colors/prompts), quiet logs |
| `-DskipTests` | Tests CI mein alag step mein chalao; image build mein DB nahi hota |
| `-Djarmode=tools ... extract --layers` | Fat jar ko 4 folders mein todta hai. Har folder alag `COPY` = alag layer |
| `FROM ...jre...` | Naya stage, naya base. Pichhle stage ka JDK, Maven, `.m2`, `src`, sab peeche chhoot gaya |
| `groupadd/useradd --system` | Non-root user banao |
| `COPY --from=build` | Sirf zaroori output pichhle stage se uthao |
| `USER akm` | Iske baad ki saari instructions aur container ka process is user se chalega |
| `MaxRAMPercentage=75.0` | Heap = container memory limit ka 75%. Lesson 8 mein detail |
| `ENTRYPOINT` exec form | Java PID 1, SIGTERM seedha milega, graceful shutdown hoga |

`akm-ride-service/Dockerfile` bilkul same hai, bas `EXPOSE 8081`. Dono folders mein `Dockerfile` aur `.dockerignore` ready hain.

```bash
cd akm-service-center
docker build -t akm-service-center:0.2.0 .
docker images akm-service-center            # 0.1.0-naive vs 0.2.0 ka size compare karo
docker history akm-service-center:0.2.0     # alag-alag layers: dependencies (bada), application (chhota)
docker run --rm --entrypoint whoami akm-service-center:0.2.0     # akm  (root nahi)
docker run --rm --entrypoint ls akm-service-center:0.2.0 /app    # app.jar  lib
```

### Jaan-boojhke todo: cache ko dekhna aur todna

```bash
# 1) Bina kuch badle rebuild: sab CACHED, ~1-2 sec
time docker build -t akm-service-center:0.2.0 .

# 2) Sirf ek Java file badlo (koi comment add karo), rebuild
time docker build -t akm-service-center:0.2.1 .
#    -> "dependency:go-offline" step CACHED. Sirf compile + package dobara.

# 3) pom.xml mein koi chhoti cheez badlo (e.g. <description>), rebuild
time docker build -t akm-service-center:0.2.2 .
#    -> dependencies poori dobara download. Kaafi slow.

# 4) Cache poora ignore karo
time docker build --no-cache -t akm-service-center:0.2.3 .

# 5) Galti dekho: Dockerfile mein `COPY . .` ko dependency step se PEHLE rakh do.
#    Ab har code change pe dependencies dobara download hongi. Order matters!
```

Teeno timings note karo. Interview mein **numbers ke saath** bolna strong lagta hai.

**Pro tip (BuildKit cache mount):** `~/.m2` ko builds ke beech persist karo, pom badalne pe bhi sirf nayi dependency download hogi:

```dockerfile
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q package -DskipTests
```

### Interview questions

<details><summary>Q1. Multi-stage build kya hai, aur image kaise chhoti hoti hai?</summary>

Ek Dockerfile mein multiple `FROM`. Build stage mein JDK, Maven, source, `.m2` cache. Final stage sirf JRE pe based hai aur `COPY --from=build` se sirf output leta hai. Final image mein sirf aakhri stage ki layers jaati hain, build tools nahi. Fayde: chhoti image, kam attack surface, aur build host-independent.
</details>

<details><summary>Q2. Docker layer cache kaise kaam karta hai? Dependency caching kaise karoge?</summary>

Har instruction ka cache key = parent layer + instruction text (+ `COPY`/`ADD` ke liye files ka checksum). Ek layer invalidate hui toh uske baad ki **sab** layers rebuild hoti hain. Isliye pehle `pom.xml` copy karke `dependency:go-offline`, phir `src` copy. Code change pe dependency layer cached rahegi. Aur aage: BuildKit `--mount=type=cache` se `.m2` persist.
</details>

<details><summary>Q3. <code>COPY</code> vs <code>ADD</code>?</summary>

`COPY` sirf local files copy karta hai, predictable hai. `ADD` extra magic karta hai: local tar auto-extract, aur URL se download. Default `COPY` use karo; `ADD` sirf tar extraction chahiye tab. URL download ke liye `RUN curl` behtar hai (checksum verify aur cleanup same layer mein kar sakte ho).
</details>

---

## Lesson 4: Networking

**Concept:**
- Har container ka apna network namespace (apna IP, apna `localhost`).
- **Default `bridge` network:** containers IP se baat kar sakte hain, **naam se nahi** (no DNS).
- **User-defined bridge network:** Docker ka embedded DNS (`127.0.0.11`) **container name → IP** resolve karta hai. Production mein hamesha yahi.
- `-p 8082:8082` sirf **host → container** ke liye hai. Container → container same network pe **container port** pe directly baat karte hain.

**Kyun zaroori hai:** Container restart hone pe IP badal jaata hai. IP hardcode kiya toh har restart pe app toot jayega. Service names (DNS) stable hain.

Network drivers ek line mein:

| Driver | Kab |
|---|---|
| `bridge` (user-defined) | Single host pe containers. **99% cases** |
| `host` | Container host ka network seedha use kare (no isolation, no `-p`). Linux only |
| `none` | Koi network nahi (batch jobs, security) |
| `overlay` | Multiple hosts (Swarm / multi-node) |

### Step 1: Default bridge pe DNS nahi hai

```bash
docker run -d --name ping-target alpine:3.20 sleep 3600
docker run --rm alpine:3.20 ping -c 1 ping-target
# ping: bad address 'ping-target'     <- naam resolve nahi hua
docker rm -f ping-target
```

### Step 2: Custom network banao, poora stack usmein daalo

```bash
docker network create akm-net
docker network ls

# Purane containers hatao (data Lesson 5 tak jaane do)
docker rm -f akm-postgres akm-mongo

docker run -d --name akm-postgres --network akm-net \
  -e POSTGRES_DB=akm_service -e POSTGRES_USER=akm -e POSTGRES_PASSWORD=akm_local_pw \
  postgres:16.4-alpine
docker run -d --name akm-mongo --network akm-net mongo:7.0.14
# Note: DBs pe -p NAHI lagaya. Bahar se access ki zaroorat nahi = kam attack surface.

docker run -d --name akm-service-center --network akm-net -p 8082:8082 \
  -e DB_URL=jdbc:postgresql://akm-postgres:5432/akm_service \
  akm-service-center:0.2.0

docker build -t akm-ride-service:0.2.0 ./akm-ride-service
docker run -d --name akm-ride-service --network akm-net -p 8081:8081 \
  -e MONGODB_URI=mongodb://akm-mongo:27017/akm_rides \
  -e SERVICE_CENTER_URL=http://akm-service-center:8082 \
  akm-ride-service:0.2.0
```

### Step 3: DNS aur network inspect karo

```bash
docker run --rm --network akm-net alpine:3.20 nslookup akm-postgres
#   Name: akm-postgres   Address: 172.18.0.2
docker run --rm --network akm-net alpine:3.20 cat /etc/resolv.conf
#   nameserver 127.0.0.11        <- Docker ka embedded DNS
docker network inspect akm-net   # "Containers" section mein sab ke IPs
docker port akm-ride-service     # 8081/tcp -> 0.0.0.0:8081
```

### Step 4: End-to-end test

```bash
curl -X POST localhost:8082/api/service/records -H 'Content-Type: application/json' \
  -d '{"bikeNumber":"WB-01-AKM-1","centerName":"Kolkata Central","serviceDate":"2026-11-20"}'
curl -X POST localhost:8081/api/rides -H 'Content-Type: application/json' \
  -d '{"bikeNumber":"WB-01-AKM-1","riderName":"Akhil","route":"Kolkata-Darjeeling"}'
```

Request flow: `laptop:8081 → (port mapping) → ride-service container → (DNS: akm-service-center) → service-center:8082 → (DNS: akm-postgres) → postgres:5432`.

### Jaan-boojhke todo: galat network

```bash
docker rm -f akm-ride-service
docker run -d --name akm-ride-service -p 8081:8081 \
  -e MONGODB_URI=mongodb://akm-mongo:27017/akm_rides \
  -e SERVICE_CENTER_URL=http://akm-service-center:8082 \
  akm-ride-service:0.2.0                      # --network bhool gaye = default bridge
curl -X POST localhost:8081/api/rides -H 'Content-Type: application/json' \
  -d '{"bikeNumber":"WB-01-AKM-1","riderName":"Akhil","route":"X"}'
docker logs akm-ride-service | grep -i -m3 -E "unknownhost|resolve"
# UnknownHostException: akm-service-center
```

Fix bina container recreate kiye:

```bash
docker network connect akm-net akm-ride-service    # running container ko network mein jodo
# (docker network disconnect akm-net <c> ulta karta hai)
```

**Doosra jaal:** `SERVICE_CENTER_URL=http://akm-service-center:9999` jaisa galat port. Container-to-container mein **host-mapped port nahi, container port** use hota hai. Agar `-p 9082:8082` hota tab bhi andar se `:8082` hi lagta.

**Production gotcha:** Linux pe `-p 5432:5432` karne se Docker apne iptables rules likhta hai jo **`ufw` ko bypass karte hain**. DB port internet pe khul jaata hai. Isliye DBs pe `-p` mat lagao, ya `-p 127.0.0.1:5432:5432` (sirf localhost) karo.

### Interview questions

<details><summary>Q1. Do containers aapas mein kaise baat karte hain?</summary>

Same **user-defined network** pe daalo. Docker ka embedded DNS (127.0.0.11) container name (aur compose mein service name / aliases) ko IP mein resolve karta hai. Target ka **container port** use hota hai, host-mapped port nahi. Default bridge pe naam se resolution nahi hota (sirf legacy `--link`).
</details>

<details><summary>Q2. Container ke andar <code>localhost</code> kise point karta hai? Host DB se kaise connect karoge?</summary>

Container khud ko, kyunki network namespace alag hai. Host ke liye: Docker Desktop pe `host.docker.internal`; Linux pe `--add-host=host.docker.internal:host-gateway`; ya `--network host` (Linux only, isolation khatam).
</details>

<details><summary>Q3. <code>-p 8080:80</code> mein kaunsa port kiska hai? <code>-p 127.0.0.1:8080:80</code> kyun?</summary>

`HOST:CONTAINER`. Host ka 8080 → container ka 80. Bina IP ke Docker `0.0.0.0` pe bind karta hai, yaani har interface pe, internet samet. Linux pe yeh ufw ko bypass kar deta hai. `127.0.0.1:` prefix se sirf local machine se access hoga; debug ports aur DBs ke liye yahi karo.
</details>

---

## Lesson 5: Volumes aur data persistence

**Concept:** Container ka writable layer container ke saath mar jaata hai. Persistent data ke liye 3 options:

| Type | Syntax | Kahan rehta hai | Kab use karo |
|---|---|---|---|
| **Named volume** | `-v akm-pg-data:/var/lib/postgresql/data` | Docker manage karta hai (`/var/lib/docker/volumes/...`) | **DB data**. Portable, permissions Docker sambhalta hai |
| **Bind mount** | `-v ./nginx/default.conf:/etc/nginx/conf.d/default.conf:ro` | Host ka exact path | Config files, dev mein source code |
| **tmpfs** | `--tmpfs /tmp` | RAM | Temp/sensitive data, disk pe nahi likhna |

**Kyun zaroori hai:** Lesson 1 mein dekha: `docker rm` = DB data gayab. Prod mein ek galat `docker compose down -v` ya container recreate (image upgrade) = customer data gayab.

### Step 1: Named volume ke saath Postgres

```bash
docker volume create akm-pg-data
docker volume ls
docker rm -f akm-postgres
docker run -d --name akm-postgres --network akm-net \
  -e POSTGRES_DB=akm_service -e POSTGRES_USER=akm -e POSTGRES_PASSWORD=akm_local_pw \
  -v akm-pg-data:/var/lib/postgresql/data \
  postgres:16.4-alpine
docker restart akm-service-center       # naya DB container, app ko reconnect karao

# Data daalo
curl -X POST localhost:8082/api/service/records -H 'Content-Type: application/json' \
  -d '{"bikeNumber":"WB-02-AKM-7","centerName":"Siliguri","serviceDate":"2026-12-01"}'
```

### Step 2: Persistence proof

```bash
docker rm -f akm-postgres                # container gaya
docker volume ls                         # akm-pg-data abhi bhi hai!
docker run -d --name akm-postgres --network akm-net \
  -e POSTGRES_DB=akm_service -e POSTGRES_USER=akm -e POSTGRES_PASSWORD=akm_local_pw \
  -v akm-pg-data:/var/lib/postgresql/data \
  postgres:16.4-alpine
docker exec -it akm-postgres psql -U akm -d akm_service -c "select bike_number, center_name from service_record;"
#  WB-02-AKM-7 | Siliguri      <- data zinda hai
```

Same kaam Mongo ke liye karo: `-v akm-mongo-data:/data/db`.

### Step 3: Inspect, backup, restore

```bash
docker volume inspect akm-pg-data         # "Mountpoint": host pe kahan hai

# Logical backup (DB ke liye best: version-independent)
docker exec akm-postgres pg_dump -U akm akm_service > backup.sql
docker exec -i akm-postgres psql -U akm -d akm_service < backup.sql      # restore

# Generic volume backup (kisi bhi volume ke liye): throwaway alpine container
docker run --rm -v akm-pg-data:/data -v "$(pwd)":/backup alpine:3.20 \
  tar czf /backup/pg-data.tgz -C /data .
```

### Step 4: Bind mount (read-only config)

```bash
mkdir -p demo && echo "<h1>AKM</h1>" > demo/index.html
docker run -d --name web -p 8090:80 -v "$(pwd)/demo":/usr/share/nginx/html:ro nginx:1.27.3-alpine
curl localhost:8090                        # <h1>AKM</h1>
echo "<h1>AKM v2</h1>" > demo/index.html
curl localhost:8090                        # turant badal gaya. Host file seedha andar dikhti hai
docker rm -f web
```

`--mount` syntax zyada explicit hai (prod scripts mein prefer karo):

```bash
--mount type=volume,src=akm-pg-data,dst=/var/lib/postgresql/data
--mount type=bind,src="$(pwd)/demo",dst=/usr/share/nginx/html,readonly
```

### Jaan-boojhke todo

1. **Galat path pe volume:** `-v akm-pg-data:/data` lagao (Postgres `/var/lib/postgresql/data` mein likhta hai), data daalo, `rm -f`, wapas chalao. Data gayab, kyunki volume galat folder pe tha. **Image ke docs mein data path hamesha check karo.**
2. **Anonymous volumes:** Postgres image `VOLUME` declare karta hai. Bina `-v` ke chalao, phir `docker volume ls` karo: random hash naam ka volume dikhega. `docker rm` usse delete nahi karta (`docker rm -v` karta hai). Time ke saath disk bharta hai: `docker volume prune`.
3. **Delete:** `docker volume rm akm-pg-data` tab tak fail hoga jab tak koi container (stopped bhi) use kar raha hai.

### Interview questions

<details><summary>Q1. Named volume vs bind mount?</summary>

Named volume Docker manage karta hai: host path abstract, portable, backup/driver support, aur container ke existing files se pre-populate hota hai. DB data ke liye best. Bind mount host ka exact path mount karta hai: config files aur dev hot-reload ke liye. Bind mount mein host ki permissions/UID ki problems aati hain, aur host path pe dependency hoti hai.
</details>

<details><summary>Q2. <code>docker compose down</code> karne se DB data jayega?</summary>

`down` containers aur networks hatata hai, **named volumes nahi**, toh data bachega. `down -v` volumes bhi delete karta hai, toh data gaya. Prod mein `-v` kabhi mat chalao.
</details>

<details><summary>Q3. Container ka writable layer DB ke liye kyun bura hai, sirf data loss ke alawa?</summary>

Copy-on-write (overlay2) filesystem write-heavy workloads ke liye slow hai. Container recreate (image upgrade) pe data chala jaata hai. Backup/migrate karna mushkil hai. Volume overlay ko bypass karta hai, toh native disk performance milti hai.
</details>

---

## Lesson 6: Config, env vars aur secrets

**Concept:** **Ek image, har environment** (dev/staging/prod). Config runtime pe env vars se aata hai ([12-factor](https://12factor.net/config)). Spring Boot ki **relaxed binding**: `spring.datasource.url` ↔ `SPRING_DATASOURCE_URL` (dots → `_`, dashes hatao, uppercase).

**Kyun zaroori hai:** Agar DB password image mein bake kiya, toh jiske paas image hai (registry access, leaked tarball) uske paas password hai. Aur password rotate karne ke liye naya image banana padega.

### Spring Boot property precedence (upar wala jeetta hai)

1. Command-line args: `java -jar app.jar --server.port=9000`
2. `SPRING_APPLICATION_JSON`
3. **OS environment variables**: `SPRING_DATASOURCE_URL`, `DB_URL`
4. Profile-specific files: `application-prod.properties`
5. `application.properties`

Matlab `SPRING_DATASOURCE_URL` env var `application.properties` ki `spring.datasource.url` line ko **bina placeholder ke bhi** override kar dega.

Relaxed binding examples:

| Property | Env var |
|---|---|
| `spring.datasource.url` | `SPRING_DATASOURCE_URL` |
| `spring.profiles.active` | `SPRING_PROFILES_ACTIVE` |
| `akm.service-center.url` | `AKM_SERVICECENTER_URL` (dash hata do) |
| `spring.mongodb.uri` | `SPRING_MONGODB_URI` |

### Step 1: Env vars teen tarah se

```bash
docker rm -f akm-service-center          # Lesson 4 wala container hatao (port 8082 free karo)

# 1) -e  (relaxed binding: placeholder DB_URL nahi, seedha Spring property)
docker run -d --name akm-service-center --network akm-net -p 8082:8082 \
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://akm-postgres:5432/akm_service \
  -e SPRING_PROFILES_ACTIVE=docker \
  akm-service-center:0.2.0
docker logs akm-service-center | grep -i "profile"     # The following 1 profile is active: "docker"
docker rm -f akm-service-center

# 2) --env-file
cat > sc.env <<'EOF'
SPRING_DATASOURCE_URL=jdbc:postgresql://akm-postgres:5432/akm_service
SPRING_DATASOURCE_USERNAME=akm
SPRING_DATASOURCE_PASSWORD=akm_local_pw
EOF
docker run -d --name akm-service-center --network akm-net -p 8082:8082 \
  --env-file sc.env akm-service-center:0.2.0

# 3) Andar kya pahuncha, verify karo
docker exec akm-service-center env | grep SPRING_
docker inspect -f '{{.Config.Env}}' akm-service-center    # password yahan bhi dikhta hai. Neeche dekho kyun yeh problem hai
```

### `ARG` vs `ENV`

| | `ARG` | `ENV` |
|---|---|---|
| Kab available | Sirf **build time** (`docker build --build-arg VERSION=1.2`) | Build time + **runtime** (container mein) |
| Use case | Base image version, build flags | App defaults (`JAVA_TOOL_OPTIONS`) |
| Secret rakh sakte ho? | **Nahi**, `docker history` mein dikhta hai | **Nahi**, `docker inspect` mein dikhta hai |

### Jaan-boojhke todo: secret leak

```dockerfile
# Dockerfile mein temporarily add karo:
ENV DB_PASSWORD=super_secret_123
```

```bash
docker build -t leak-test:0.1 ./akm-service-center
docker history --no-trunc leak-test:0.1 | grep super_secret      # dikh gaya
docker inspect leak-test:0.1 --format '{{.Config.Env}}'          # yahan bhi
docker rmi leak-test:0.1                                          # line hatao, image delete karo
```

Lesson: **image mein jo gaya, woh hamesha ke liye gaya.** Baad ki layer mein `unset` ya `rm` karne se pichhli layer se nahi hatta.

**Runtime `-e` bhi perfect secret nahi hai:** `docker inspect <container>` mein env dikhte hain. Jinke paas Docker access hai, unke liye sab visible hai. Better options:
- **Compose secrets:** file `/run/secrets/<name>` pe mount hoti hai. Spring mein `spring.config.import=configtree:/run/secrets/` se properties ban jaati hain.
- **Build-time secret** (e.g. private Maven repo ka `settings.xml`): BuildKit secret mount. Layer mein save nahi hota:
  ```dockerfile
  RUN --mount=type=secret,id=maven_settings,target=/root/.m2/settings.xml ./mvnw -B package
  ```
  ```bash
  docker build --secret id=maven_settings,src=$HOME/.m2/settings.xml -t app:1.0 .
  ```
- Prod mein: cloud secret manager (AWS Secrets Manager, Vault) ya kam se kam server pe `chmod 600 .env`.

### Interview questions

<details><summary>Q1. Same image dev aur prod mein kaise chalaoge?</summary>

Saara env-specific config env vars / mounted files se. Spring relaxed binding (`SPRING_DATASOURCE_URL`), `SPRING_PROFILES_ACTIVE`, aur `${VAR:default}` placeholders. Image immutable rehti hai; staging mein jo image test hui, wahi digest prod mein promote hota hai.
</details>

<details><summary>Q2. Docker image mein secrets kyun nahi rakhne chahiye? Build ke time secret chahiye toh?</summary>

Har layer aur metadata permanent hai: `docker history`, `docker inspect`, ya `docker save` karke tar khol ke koi bhi padh sakta hai. Baad ki layer mein delete karne se bhi pichhli layer mein rehta hai. Build-time secret ke liye BuildKit `RUN --mount=type=secret`, jo sirf us RUN ke dauraan mount hota hai aur layer mein save nahi hota.
</details>

<details><summary>Q3. <code>ARG</code> aur <code>ENV</code> mein fark?</summary>

`ARG` sirf build ke dauraan (`--build-arg`), container runtime mein nahi hota. `ENV` image mein persist hota hai aur running container mein available hai. `FROM` se pehle declare kiya `ARG` sirf `FROM` line mein kaam karta hai (e.g. `ARG JAVA_VERSION=21` / `FROM eclipse-temurin:${JAVA_VERSION}-jre-noble`).
</details>

---

## Lesson 7: Docker Compose (poora stack)

**Concept:** Ab tak 4-5 lambe `docker run` commands, network, volumes, sab haath se. **Compose** yeh sab ek YAML file mein declare karta hai: `docker compose up` = poora stack. Compose apne aap ek project network banata hai jismein **service name = DNS name**.

**Kyun zaroori hai:** Naye developer ka onboarding "yeh 12 steps follow karo" se `docker compose up` ban jaata hai. Aur `depends_on` + healthcheck ke bina app DB ready hone se pehle start hoke crash karta hai (classic race condition).

### Step 1: Redis cache (ride-service)

> ✅ **Code mein pehle se hai, par default OFF hai.** Isliye Lesson 1-6 bina Redis ke chalte hain. Compose env vars se ON karta hai. Lesson 6 ka "same image, config env se" ka asli example yahi hai.

`akm-ride-service/pom.xml` mein yeh dependencies hain:

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-data-redis</artifactId>
</dependency>
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-cache</artifactId>
</dependency>
```

Main class pe `@EnableCaching`, aur `ServiceCenterClient.isOverdue()` pe `@Cacheable("overdue")`. Properties:

```properties
spring.cache.type=${CACHE_TYPE:none}          # none = @Cacheable kuch nahi karta
spring.data.redis.host=${REDIS_HOST:localhost}
spring.cache.redis.time-to-live=10m
management.health.redis.enabled=false         # warna Redis na ho toh health DOWN
```

Compose mein `CACHE_TYPE=redis` aur `MANAGEMENT_HEALTH_REDIS_ENABLED=true` (relaxed binding!) set hote hain. Test kiya hua: compose mein Redis stop karo toh `ride-service` health `DOWN` ho jaata hai; bina in env vars ke wahi image bina Redis ke `UP` rehti hai.

### Step 2: `.env` aur `.env.example`

`.env.example` (git mein commit hota hai):

```
DB_USER=akm
DB_PASSWORD=change_me
APP_VERSION=0.2.0
```

```bash
cp .env.example .env       # .env .gitignore mein hai, kabhi commit nahi
```

Compose `.env` file ko automatically padhta hai aur `${DB_USER}` jaise variables YAML mein substitute karta hai.

### Step 3: `compose.yaml`

> **Predict karo:** Kitni services? Kaun kis pe depend karega? Kaunse ports bahar khulne chahiye? Volumes kitne?

```yaml
name: akm-touring

services:
  mongo:
    image: mongo:7.0.14
    volumes:
      - mongo-data:/data/db
    healthcheck:
      test: ["CMD", "mongosh", "--quiet", "--eval", "db.adminCommand('ping').ok"]
      interval: 10s
      timeout: 5s
      retries: 5
      start_period: 20s
    networks: [data]

  postgres:
    image: postgres:16.4-alpine
    environment:
      POSTGRES_DB: akm_service
      POSTGRES_USER: ${DB_USER}
      POSTGRES_PASSWORD: ${DB_PASSWORD}
    volumes:
      - pg-data:/var/lib/postgresql/data
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U $${POSTGRES_USER} -d $${POSTGRES_DB}"]
      interval: 5s
      timeout: 3s
      retries: 10
    networks: [data]

  redis:
    image: redis:7.4.1-alpine
    healthcheck:
      test: ["CMD", "redis-cli", "ping"]
      interval: 5s
      timeout: 3s
      retries: 5
    networks: [data]

  service-center:
    build: ./akm-service-center
    image: akm-service-center:${APP_VERSION:-0.2.0}
    environment:
      SPRING_DATASOURCE_URL: jdbc:postgresql://postgres:5432/akm_service
      SPRING_DATASOURCE_USERNAME: ${DB_USER}
      SPRING_DATASOURCE_PASSWORD: ${DB_PASSWORD}
    depends_on:
      postgres:
        condition: service_healthy
    healthcheck:
      test: ["CMD-SHELL", "curl -fsS http://localhost:8082/actuator/health || exit 1"]
      interval: 10s
      timeout: 3s
      retries: 5
      start_period: 40s
    ports:
      - "127.0.0.1:8082:8082"       # sirf debugging ke liye; prod mein hata denge
    networks: [edge, data]

  ride-service:
    build: ./akm-ride-service
    image: akm-ride-service:${APP_VERSION:-0.2.0}
    environment:
      MONGODB_URI: mongodb://mongo:27017/akm_rides
      SERVICE_CENTER_URL: http://service-center:8082
      REDIS_HOST: redis
      CACHE_TYPE: redis                         # Lesson 7: cache ON
      MANAGEMENT_HEALTH_REDIS_ENABLED: "true"   # Redis down = ride-service unhealthy
    depends_on:
      mongo:
        condition: service_healthy
      redis:
        condition: service_healthy
      service-center:
        condition: service_healthy
    healthcheck:
      test: ["CMD-SHELL", "curl -fsS http://localhost:8081/actuator/health || exit 1"]
      interval: 10s
      timeout: 3s
      retries: 5
      start_period: 40s
    ports:
      - "127.0.0.1:8081:8081"
    networks: [edge, data]

volumes:
  mongo-data:
  pg-data:

networks:
  edge:     # nginx <-> apps
  data:     # apps <-> databases. nginx yahan nahi hai, isliye DB tak pahunch nahi sakta
```

Key points:

| Cheez | Kyun |
|---|---|
| No `version:` key | Purana hai, Compose v2+ mein ignore hota hai (warning deta hai) |
| `name:` | Project name. Containers `akm-touring-ride-service-1` jaise naam paate hain |
| `build` + `image` | `build` se image banao aur use `image` ka naam/tag do |
| `$${POSTGRES_USER}` | `$$` = literal `$`. Variable container ke andar resolve hoga, compose file load hote waqt nahi |
| `depends_on.condition: service_healthy` | Sirf start order nahi, **healthcheck pass hone tak wait**. Short form `depends_on: [postgres]` sirf container *start* hone ka wait karta hai, DB *ready* hone ka nahi |
| `curl ... \|\| exit 1` | Healthcheck exit code: 0 = healthy, 1 = unhealthy. `curl -f` HTTP 4xx/5xx pe fail karta hai; actuator DOWN pe 503 deta hai |
| `start_period` | JVM warm-up ka time. Is dauraan fail hone wale checks retries mein count nahi hote |
| `edge` / `data` networks | Network segmentation: proxy kabhi DB tak nahi pahunch sakta |
| `127.0.0.1:` ports | Debug ke liye local access, internet se nahi |

### Step 4: Chalao

```bash
# Purane manual containers hatao (Lesson 4-6 wale). Volumes aur network bache rahenge
docker rm -f akm-ride-service akm-service-center akm-postgres akm-mongo
docker compose config             # final merged YAML (.env substitute hoke). Typos yahin pakdo
docker compose up -d --build
docker compose ps
```

Expected `docker compose ps` (1-2 minute baad):

```
NAME                              SERVICE          STATUS
akm-touring-mongo-1               mongo            Up (healthy)
akm-touring-postgres-1            postgres         Up (healthy)
akm-touring-redis-1               redis            Up (healthy)
akm-touring-service-center-1      service-center   Up (healthy)
akm-touring-ride-service-1        ride-service     Up (healthy)
```

### Compose daily commands

```bash
docker compose logs -f ride-service              # ek service ke logs follow
docker compose logs --tail 50                    # sabke last 50
docker compose exec postgres psql -U akm -d akm_service
docker compose exec redis redis-cli KEYS '*'     # cache keys dikhengi
docker compose restart service-center
docker compose stop                              # containers stop (delete nahi)
docker compose start
docker compose up -d --build ride-service        # sirf ek service rebuild + recreate
docker compose up -d --no-deps ride-service      # dependencies ko touch kiye bina
docker compose pull                              # images update (prod pe)
docker compose top
docker compose images
docker compose down                              # containers + network hatao, VOLUMES BACHTE HAIN
docker compose down -v                           # volumes bhi hatao = DATA GAYA
```

### Jaan-boojhke todo

```bash
# 1) DB maaro, health dekho
docker compose stop postgres
sleep 40 && docker compose ps                       # service-center: (unhealthy)
docker inspect --format '{{json .State.Health}}' akm-touring-service-center-1
docker compose start postgres                       # wapas healthy

# 2) Race condition: service-center ke depends_on ko short form `depends_on: [postgres]` karo,
#    phir `docker compose down -v && docker compose up -d`.
#    Pehli startup pe Postgres init hota hai; app ke crash hone ke chances dekho (logs mein "Connection refused").

# 3) Redis cache proof: ek ride start karo, phir
docker compose exec redis redis-cli KEYS '*'             # "overdue::WB-01-AKM-1"
docker compose exec redis redis-cli TTL 'overdue::WB-01-AKM-1'   # ~600 sec (10m TTL)
docker compose stop service-center                       # service-center band...
#    ...usi bike ki ride dobara start karo: chal jayegi, kyunki jawab cache se aaya.
#    Nayi bike ke liye fail hogi. Cache ka fayda aur stale data ka risk, dono dikh gaye.
docker compose start service-center
```

### Interview questions

<details><summary>Q1. <code>depends_on</code> kya guarantee karta hai?</summary>

Short form sirf **start order** guarantee karta hai: container start hua, app ready hua ya nahi isse matlab nahi. `condition: service_healthy` target ke healthcheck pass hone tak wait karta hai. `service_completed_successfully` migrations/init jobs ke liye. Phir bhi app mein retry/backoff rakho, kyunki runtime pe DB restart ho sakta hai aur depends_on sirf startup pe kaam karta hai.
</details>

<details><summary>Q2. Compose mein services ek doosre ko kaise dhundhti hain?</summary>

Compose ek default network banata hai (ya jo declare karo); har service ka naam DNS name hai. `ride-service` andar se `http://service-center:8082` call karta hai. Scale karne pe (`--scale ride-service=3`) DNS multiple IPs return karta hai (basic round-robin).
</details>

<details><summary>Q3. <code>docker compose down</code> vs <code>stop</code> vs <code>down -v</code>?</summary>

`stop`: containers ruk jaate hain, delete nahi hote (`start` se wapas). `down`: containers + networks delete, named volumes bachte hain. `down -v`: volumes bhi delete, data gaya. `down --rmi local`: build ki hui images bhi.
</details>

---

## Lesson 8: Production

### 8.1 Image tagging aur registry

**Concept:** Tag ek **mutable pointer** hai, digest (`sha256:...`) immutable hai. `latest` ka matlab "naya" nahi, bas default tag naam hai, aur kisi ko nahi pata ki usmein kya hai. Isliye rollback impossible.

**Tagging strategy:** `1.4.2` (semver) + `sha-3f9c2ab` (git commit). Deploy pe exact version, rollback = purana tag.

```bash
# GHCR (GitHub Container Registry). Token: GitHub → Settings → Developer settings → PAT (write:packages)
echo "$GHCR_TOKEN" | docker login ghcr.io -u akhilmondal --password-stdin

docker tag akm-ride-service:0.2.0 ghcr.io/akhilmondal/akm-ride-service:0.2.0
docker push ghcr.io/akhilmondal/akm-ride-service:0.2.0
docker images --digests | grep akm-ride-service      # digest note karo

# Code mein chhota change karo, 0.2.1 build karke push karo:
docker push ghcr.io/akhilmondal/akm-ride-service:0.2.1
#   Layer already exists   <- dependencies layer
#   Pushed                 <- sirf application layer (KBs). Layered jar ka fayda yahan dikhta hai

docker pull ghcr.io/akhilmondal/akm-ride-service:0.2.1
docker pull ghcr.io/akhilmondal/akm-ride-service@sha256:<digest>    # bilkul immutable
docker logout ghcr.io
```

`--password-stdin` isliye ki password shell history aur `ps` output mein na aaye.

### 8.2 Restart policies

| Policy | Behaviour |
|---|---|
| `no` (default) | Kabhi restart nahi |
| `on-failure[:5]` | Sirf non-zero exit pe, max 5 baar |
| `always` | Hamesha, manual `stop` ke baad bhi daemon restart pe wapas |
| `unless-stopped` | `always` jaisa, par manually stop kiya toh reboot ke baad bhi stopped rahega. **Prod default** |

```bash
docker run -d --restart unless-stopped ...
docker update --restart unless-stopped akm-ride-service     # running container pe
```

### 8.3 Log rotation

**Problem:** Default `json-file` driver **logs ko rotate nahi karta** (Linux). 3 mahine baad `/var/lib/docker/containers/<id>/<id>-json.log` 40GB, disk full, DB writes fail, raat 3 baje outage.

```bash
# Per container
docker run -d --log-opt max-size=10m --log-opt max-file=3 ...
```

```json
// Daemon-wide: /etc/docker/daemon.json  (sirf NAYE containers pe lagta hai)
{
  "log-driver": "json-file",
  "log-opts": { "max-size": "10m", "max-file": "3" }
}
```

```bash
sudo systemctl restart docker
docker inspect --format '{{.HostConfig.LogConfig}}' <container>
```

### 8.4 Resource limits + JVM memory

> **Pehle yeh dekho (dev compose, koi limit nahi):**
> ```bash
> docker compose exec ride-service java -XX:+PrintFlagsFinal -version | grep " MaxHeapSize"
> ```
> Test mein `MaxHeapSize = 6010437632` (~6GB) aaya. Limit nahi hai, toh JVM ne Docker Desktop VM ki **poori RAM** ka 75% le liya. Ek server pe 5 aise containers hon toh har ek sochta hai ki poori machine uski hai. Isliye limits zaroori hain.

**Concept:** Bina limit ke ek container host ki poori RAM kha sakta hai aur baaki sab ko le doobega. `--memory` cgroup limit lagata hai. JDK 10+ **container-aware** hai: heap container limit ke hisaab se set hota hai, host RAM ke hisaab se nahi. Par default max heap sirf **~25%** hota hai, toh 512MB container mein ~128MB heap: bekaar.

**Kyun zaroori hai:** Do failure modes hain:
- Heap limit se zyada set kiya (`-Xmx1g` in 512MB container): kernel container ko **SIGKILL** karta hai. Exit code **137**, `OOMKilled=true`. **Logs mein koi Java stack trace nahi aata**, isliye debug karna mushkil hai.
- `MaxRAMPercentage=75`: heap limit ke andar rehta hai, aur bachi 25% metaspace, thread stacks, direct buffers, GC ke liye. Heap bhara toh `java.lang.OutOfMemoryError` **logs mein dikhta hai**, debuggable hai.

```bash
# docker run mein:   docker run -d -m 512m --cpus 1.0 ...
# compose mein:      deploy.resources.limits (8.7 mein compose.prod.yaml dekho)
docker compose -f compose.yaml -f compose.prod.yaml up -d --build   # local build, ghcr.io/... naam se tag hoga
docker stats --no-stream                 # MEM USAGE / LIMIT column: ~250MiB / 512MiB
docker compose exec ride-service java -XX:+PrintFlagsFinal -version | grep -E "MaxHeapSize|UseContainerSupport"
#   MaxHeapSize = ~402653184  (~384MB = 75% of 512MB)
#   UseContainerSupport = true
docker update --memory 768m --memory-swap 768m akm-touring-ride-service-1   # bina restart ke limit badlo
```

> `compose.prod.yaml` 8.7 mein hai. Pehle use bana lo, phir yeh block chalao.

### Jaan-boojhke todo: OOMKilled vs OutOfMemoryError

```bash
# Ek Java program jo memory khata jaata hai, 128MB container mein, heap 1GB allowed
docker run --name oom-demo -m 128m --memory-swap 128m eclipse-temurin:21-jdk-noble sh -c '
printf "class Oom { public static void main(String[] a) throws Exception { var l = new java.util.ArrayList<byte[]>(); while (true) { l.add(new byte[10_000_000]); System.out.println(\"MB: \" + l.size()*10); Thread.sleep(50); } } }" > /tmp/Oom.java
java -Xmx1g /tmp/Oom.java'
#   MB: 80
#   Killed                  <- koi Java error nahi! Kernel ne maara
docker inspect oom-demo --format 'ExitCode={{.State.ExitCode}} OOMKilled={{.State.OOMKilled}}'
#   ExitCode=137 OOMKilled=true
docker rm oom-demo

# Ab -Xmx1g ki jagah -XX:MaxRAMPercentage=75.0 se chalao:
#   java.lang.OutOfMemoryError: Java heap space   <- stack trace logs mein
#   ExitCode=1 OOMKilled=false
```

**Exit codes yaad rakho:**

| Code | Matlab |
|---|---|
| 0 | Normal exit |
| 1 | App error (exception, `System.exit(1)`) |
| 125 | `docker run` khud fail hua (galat flag) |
| 126 | Command mili par execute nahi ho saki (permission) |
| 127 | Command nahi mili (galat ENTRYPOINT / binary missing) |
| 137 | 128 + 9 = **SIGKILL**: OOMKilled, ya stop timeout ke baad kill |
| 143 | 128 + 15 = **SIGTERM**: graceful stop hua |

### 8.5 Graceful shutdown

`docker stop` → SIGTERM → default 10s → SIGKILL. Spring Boot 3.4+ mein graceful shutdown default ON hai (`server.shutdown=graceful`): naye requests band, in-flight complete. Agar requests lambi chalti hain:

```properties
spring.lifecycle.timeout-per-shutdown-phase=20s
```

```yaml
# compose: Docker ka grace period app ke timeout se ZYADA rakho
stop_grace_period: 30s
```

### 8.6 Nginx reverse proxy

**Kyun:** Ek hi public port (80/443). TLS termination ek jagah. Apps aur DBs internet se invisible.

`nginx/default.conf`

```nginx
upstream ride_service    { server ride-service:8081; }
upstream service_center  { server service-center:8082; }

server {
    listen 80;

    location /api/rides {
        proxy_pass http://ride_service;
        proxy_set_header Host              $host;
        proxy_set_header X-Real-IP         $remote_addr;
        proxy_set_header X-Forwarded-For   $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }

    location /api/service {
        proxy_pass http://service_center;
        proxy_set_header Host              $host;
        proxy_set_header X-Real-IP         $remote_addr;
        proxy_set_header X-Forwarded-For   $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }

    location = /health { return 200 "ok\n"; }
}
```

`compose.yaml` mein yeh service pehle se hai (Lesson 7 mein `up` karte hi chal gayi thi):

```yaml
  nginx:
    image: nginx:1.27.3-alpine
    ports:
      - "80:80"
    volumes:
      - ./nginx/default.conf:/etc/nginx/conf.d/default.conf:ro
    depends_on:
      ride-service:
        condition: service_healthy
      service-center:
        condition: service_healthy
    networks: [edge]
```

```bash
docker compose up -d
curl localhost/health
curl localhost/api/rides
docker compose exec nginx nginx -t           # config syntax check
docker compose exec nginx nginx -s reload    # config change ke baad bina downtime reload
```

> **Gotcha:** Nginx upstream hostnames **startup pe ek baar** resolve karta hai. App container recreate hua (naya IP) toh nginx purane IP pe bhejta rahega aur 502 aayega. Quick fix: app update ke baad `docker compose restart nginx`. Proper fix: `resolver 127.0.0.11 valid=10s;` + `proxy_pass` mein variable use karo.

### 8.7 `compose.prod.yaml` (overrides)

```yaml
x-prod: &prod
  restart: unless-stopped
  logging:
    driver: json-file
    options: { max-size: "10m", max-file: "3" }

services:
  mongo:    { <<: *prod }
  postgres: { <<: *prod }
  redis:    { <<: *prod }
  nginx:    { <<: *prod }

  service-center:
    <<: *prod
    image: ghcr.io/akhilmondal/akm-service-center:${APP_VERSION:?APP_VERSION set karo}
    ports: !reset []                 # dev ke debug ports hatao
    stop_grace_period: 30s
    deploy:
      resources:
        limits: { memory: 512m, cpus: "1.0" }

  ride-service:
    <<: *prod
    image: ghcr.io/akhilmondal/akm-ride-service:${APP_VERSION:?APP_VERSION set karo}
    ports: !reset []
    stop_grace_period: 30s
    deploy:
      resources:
        limits: { memory: 512m, cpus: "1.0" }
```

```bash
docker compose -f compose.yaml -f compose.prod.yaml config     # merged result dekho
docker compose -f compose.yaml -f compose.prod.yaml up -d --no-build
```

`${APP_VERSION:?msg}`: variable set nahi hai toh compose error deke ruk jaata hai, galat version deploy nahi hota.

### 8.8 VPS deploy (Ubuntu 24.04)

```bash
# 1) Docker Engine install (official apt repo)
sudo apt-get update && sudo apt-get install -y ca-certificates curl
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
sudo chmod a+r /etc/apt/keyrings/docker.asc
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] \
https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo "$VERSION_CODENAME") stable" \
  | sudo tee /etc/apt/sources.list.d/docker.list > /dev/null
sudo apt-get update
sudo apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin

# 2) sudo ke bina docker (logout/login ke baad lagega)
sudo usermod -aG docker $USER
#    Warning: docker group = root ke barabar access. Sirf trusted users ko do.

# 3) Firewall: sirf SSH aur HTTP/HTTPS
sudo ufw allow OpenSSH && sudo ufw allow 80/tcp && sudo ufw allow 443/tcp && sudo ufw enable
#    Yaad rakho: Docker published ports ufw bypass karte hain, isliye prod mein sirf nginx publish kare

# 4) Log rotation daemon-wide (8.3 wala daemon.json) + sudo systemctl restart docker

# 5) Code + config
git clone https://github.com/akhilmondal/Docker-With-AI.git && cd Docker-With-AI
cp .env.example .env && nano .env && chmod 600 .env       # strong DB_PASSWORD, APP_VERSION=0.2.1
echo "$GHCR_TOKEN" | docker login ghcr.io -u akhilmondal --password-stdin

# 6) Deploy
docker compose -f compose.yaml -f compose.prod.yaml pull
docker compose -f compose.yaml -f compose.prod.yaml up -d --no-build
docker compose -f compose.yaml -f compose.prod.yaml ps
curl http://<server-ip>/health

# 7) Naya version deploy
sed -i 's/^APP_VERSION=.*/APP_VERSION=0.2.2/' .env
docker compose -f compose.yaml -f compose.prod.yaml pull ride-service service-center
docker compose -f compose.yaml -f compose.prod.yaml up -d --no-build   # sirf badli services recreate hongi
docker compose -f compose.yaml -f compose.prod.yaml restart nginx       # upstream DNS refresh

# 8) Rollback = APP_VERSION purane tag pe wapas, phir step 7 dobara
```

HTTPS ke liye: nginx + certbot, ya nginx ki jagah **Caddy** (automatic Let's Encrypt). Yeh is course ke scope ke bahar hai.

### Interview questions

<details><summary>Q1. Container exit code 137 aaya. Kaise debug karoge?</summary>

137 = SIGKILL. `docker inspect -f '{{.State.OOMKilled}}' <c>`: true hai toh memory limit cross hui. `docker stats` se usage dekho, aur check karo ki heap (`-Xmx` / `MaxRAMPercentage`) + metaspace + threads limit ke andar fit hote hain ya nahi. Fix: `MaxRAMPercentage=75` (bina hardcoded `-Xmx`), ya limit badhao. OOMKilled false hai toh shayad `docker stop` ka grace period khatam hua (app SIGTERM pe band nahi hua: shell-form ENTRYPOINT ya slow shutdown). `docker events` aur host `dmesg` bhi dekho.
</details>

<details><summary>Q2. JVM container mein memory kaise decide karta hai? Kya set karoge?</summary>

JDK 10+ (aur 8u191+) mein `UseContainerSupport` default on hai: JVM cgroup limit padhta hai. Default max heap = 25% of limit. `-Xmx` hardcode karne ki jagah `-XX:MaxRAMPercentage=75.0` do, taaki limit badalne pe heap apne aap adjust ho. 25% headroom non-heap ke liye chhodo (metaspace, thread stacks, code cache, direct buffers). Verify: `java -XX:+PrintFlagsFinal -version | grep MaxHeapSize`.
</details>

<details><summary>Q3. <code>latest</code> tag prod mein kyun nahi?</summary>

Mutable hai: aaj ka `latest` aur kal ka `latest` alag image ho sakte hain. Reproducible nahi, rollback ke liye purana version pata nahi, aur do servers pe alag versions chal sakte hain. Semver + git SHA tags use karo, aur strict immutability chahiye toh digest (`image@sha256:...`) se pin karo.
</details>

---

## Lesson 9: CI/CD with GitHub Actions

**Concept:** Har push pe CI image build kare, tag kare (git SHA + semver), aur registry pe push kare. Server sirf `pull` kare. **Server pe kabhi build mat karo.**

**Kyun zaroori hai:** Developer laptop se push = kaunsa code, kaunse local changes ke saath gaya, koi nahi jaanta. CI se har image ka git commit se traceable link banta hai.

`.github/workflows/docker.yml` (repo mein ready hai, aur `main` pe har push ke saath chalta hai. Repo ke **Actions** tab mein run dekho, aur **Packages** mein images.)

```yaml
name: build-and-push

on:
  push:
    branches: [main]
    tags: ["v*"]
  pull_request:

permissions:
  contents: read
  packages: write          # GHCR push ke liye

jobs:
  build:
    runs-on: ubuntu-24.04
    strategy:
      matrix:
        service: [akm-ride-service, akm-service-center]
    steps:
      - uses: actions/checkout@v4

      - uses: docker/setup-buildx-action@v3

      - uses: docker/login-action@v3
        if: github.event_name != 'pull_request'
        with:
          registry: ghcr.io
          username: ${{ github.actor }}
          password: ${{ secrets.GITHUB_TOKEN }}

      - id: meta
        uses: docker/metadata-action@v5
        with:
          images: ghcr.io/${{ github.repository_owner }}/${{ matrix.service }}
          tags: |
            type=sha,format=short
            type=semver,pattern={{version}}

      - uses: docker/build-push-action@v6
        with:
          context: ./${{ matrix.service }}
          push: ${{ github.event_name != 'pull_request' }}
          tags: ${{ steps.meta.outputs.tags }}
          labels: ${{ steps.meta.outputs.labels }}
          cache-from: type=gha,scope=${{ matrix.service }}
          cache-to: type=gha,mode=max,scope=${{ matrix.service }}
```

| Part | Kya karta hai |
|---|---|
| `matrix.service` | Dono services parallel build |
| `GITHUB_TOKEN` | Built-in token. `packages: write` permission se GHCR push. Koi personal token store nahi karna |
| `metadata-action` | Tags banata hai: `sha-3f9c2ab` har push pe, `0.3.0` jab `v0.3.0` git tag push ho |
| PR pe `push: false` | PR pe sirf build check, registry gandi nahi hoti |
| `cache-from/to: gha` | Layer cache GitHub Actions cache mein. Agla build cached layers reuse karta hai |

Release flow:

```bash
git tag v0.3.0 && git push origin v0.3.0
# CI → ghcr.io/akhilmondal/akm-ride-service:0.3.0 + :sha-xxxxxxx
# Server pe: APP_VERSION=0.3.0 → pull → up -d (Lesson 8.8 step 7)
```

Optional (achha signal deta hai): image vulnerability scan step, `docker scout cves` ya Trivy, jo HIGH/CRITICAL CVE pe build fail kare.

### Interview questions

<details><summary>Q1. CI mein Docker build fast kaise karoge?</summary>

Layer order sahi rakho (pom pehle, src baad mein). Buildx + remote cache (`type=gha` ya `type=registry`). Dependency cache ke liye BuildKit cache mounts. `.dockerignore` se chhota context. Multi-stage jismein independent stages parallel build hote hain.
</details>

<details><summary>Q2. Image ko kaise tag karoge taaki prod mein kya chal raha hai traceable ho?</summary>

Har build ka git SHA tag (`sha-3f9c2ab`) + release pe semver (`1.4.2`). OCI labels (`org.opencontainers.image.revision`, `source`), jo metadata-action add karta hai. Deploy digest pe. `docker inspect` se label dekh ke pata chal jaata hai ki kaunsa commit chal raha hai.
</details>

<details><summary>Q3. Server pe <code>docker build</code> karke deploy karne mein kya problem hai?</summary>

Server pe source code + build tools chahiye (attack surface badhta hai). Build time pe server ke CPU/RAM pe load (prod traffic affected). Har server pe alag build matlab non-reproducible. Rollback ke liye purani image nahi hoti. Sahi pattern: CI mein ek baar build, registry mein store, har environment same image pull kare.
</details>

---

## Debugging playbook

Container kaam nahi kar raha? Isi order mein:

```bash
# 1) Status aur exit code
docker ps -a --filter name=ride
docker inspect -f 'Status={{.State.Status}} Exit={{.State.ExitCode}} OOM={{.State.OOMKilled}} Restarts={{.RestartCount}}' <c>

# 2) Logs (crash ka reason 90% yahin hota hai)
docker logs --tail 100 <c>
docker logs --since 10m -t <c>            # timestamps ke saath

# 3) Health
docker inspect -f '{{json .State.Health}}' <c>

# 4) Andar ghuso (running container)
docker exec -it <c> sh
#    env | sort ; cat /etc/resolv.conf ; curl -v http://service-center:8082/actuator/health

# 5) Container start hote hi crash ho raha hai? ENTRYPOINT bypass karke image explore karo
docker run --rm -it --entrypoint sh akm-ride-service:0.2.0

# 6) Network debugging (curl, dig, nc, tcpdump sab ek image mein)
docker run --rm -it --network akm-touring_data nicolaka/netshoot:v0.13
#    dig postgres ; nc -zv postgres 5432

# 7) Container ke filesystem mein image se kya badla
docker diff <c>

# 8) Files bahar/andar copy
docker cp <c>:/app/logs/app.log ./app.log

# 9) Live events (die, oom, health_status)
docker events --filter container=<c>

# 10) Resources
docker stats
docker system df                           # images/containers/volumes/cache ka disk usage
```

**Common errors:**

| Error | Reason | Fix |
|---|---|---|
| `port is already allocated` | Host port pe koi aur baitha hai | `docker ps` / dusra host port use karo |
| `Connection refused localhost:5432` | Container ke andar localhost = khud | Service name use karo |
| `UnknownHostException: postgres` | Alag network pe / default bridge | Same user-defined network |
| `exec /app/mvnw: no such file or directory` ya `/bin/sh^M: bad interpreter` | `mvnw` mein Windows CRLF line endings | `.gitattributes` mein `mvnw text eol=lf`, ya `sed -i 's/\r$//' mvnw` |
| `permission denied` volume pe | Non-root user, bind-mounted folder root ka | `chown` host folder ko container UID se, ya named volume |
| Exit 137, OOMKilled=true | Memory limit cross | `MaxRAMPercentage`, limit badhao |
| `no space left on device` | Purani images/build cache/logs | `docker system df` → `docker system prune`, log rotation |
| Image change hua par container purana chal raha | Container image se **create** hote waqt bana tha | `docker compose up -d` (recreate), sirf `restart` nahi |

---

## Command cheat sheet (sab ek jagah)

### Info

```bash
docker version                    # client + server version
docker info                       # daemon info: storage driver, containers count, cgroup version
docker system df                  # disk usage
docker system df -v               # detail mein
docker events                     # live daemon events
docker context ls                 # kaunse daemon se baat ho rahi hai (local / remote)
```

### Images

```bash
docker pull postgres:16.4-alpine
docker images                     # ya: docker image ls
docker images --digests
docker image ls --filter dangling=true     # <none>:<none> images
docker build -t app:1.0 .
docker build -t app:1.0 -f Dockerfile.prod .
docker build --no-cache -t app:1.0 .
docker build --build-arg JAVA_VERSION=21 -t app:1.0 .
docker build --target build -t app:build .        # multi-stage mein sirf ek stage tak
docker build --platform linux/amd64 -t app:1.0 .  # Mac M-series se x86 server ke liye
docker buildx build --platform linux/amd64,linux/arm64 -t ghcr.io/u/app:1.0 --push .
docker tag app:1.0 ghcr.io/u/app:1.0
docker push ghcr.io/u/app:1.0
docker history app:1.0            # layers + size
docker history --no-trunc app:1.0
docker image inspect app:1.0
docker rmi app:1.0                # ya: docker image rm
docker image prune                # dangling images hatao
docker image prune -a             # jo bhi image kisi container mein use nahi ho rahi
docker save -o app.tar app:1.0    # image → tar (offline transfer)
docker load -i app.tar            # tar → image
docker builder prune              # build cache saaf
```

### Containers: `docker run` ke zaroori flags

| Flag | Kaam |
|---|---|
| `-d` | Background |
| `-it` | Interactive terminal (`-i` stdin open, `-t` TTY) |
| `--rm` | Exit hone pe auto-delete |
| `--name x` | Naam |
| `-p 8080:80` / `-p 127.0.0.1:8080:80` | Port publish |
| `-P` | Saare EXPOSEd ports random host ports pe |
| `-e K=V` / `--env-file f` | Env vars |
| `-v vol:/path` / `-v ./dir:/path:ro` | Volume / bind mount |
| `--mount type=...,src=...,dst=...` | Explicit mount syntax |
| `--tmpfs /tmp` | RAM-backed folder |
| `--network net` | Network |
| `--add-host=host.docker.internal:host-gateway` | Linux pe host access |
| `--restart unless-stopped` | Restart policy |
| `-m 512m` / `--cpus 1.0` | Resource limits |
| `--entrypoint sh` | ENTRYPOINT override |
| `-w /app` | Working dir |
| `-u 1000:1000` | User |
| `--init` | Tini as PID 1 (signal forwarding, zombie reaping) |
| `--read-only` | Root filesystem read-only (security) |
| `--health-cmd "curl -f ..."` | Runtime healthcheck |
| `--log-opt max-size=10m` | Log rotation |
| `--stop-timeout 30` | SIGTERM ke baad kitna wait |

### Containers: lifecycle aur inspection

```bash
docker run -d --name c image:tag
docker create --name c image:tag  # banao par start mat karo
docker ps                         # running
docker ps -a                      # sab (stopped bhi)
docker ps -q                      # sirf IDs (scripting ke liye)
docker ps --filter status=exited
docker ps --format 'table {{.Names}}\t{{.Status}}\t{{.Ports}}'
docker start c / docker stop c / docker restart c
docker stop -t 30 c               # 30s grace period
docker kill c                     # seedha SIGKILL
docker kill --signal=SIGHUP c
docker pause c / docker unpause c # cgroup freezer
docker rm c                       # stopped container delete
docker rm -f c                    # running ko bhi
docker rm -v c                    # anonymous volumes ke saath
docker container prune            # saare stopped containers delete
docker rename old new
docker logs c / -f / --tail 100 / --since 10m / -t
docker exec -it c sh              # (alpine/distroless mein bash nahi hota)
docker exec -u root -it c sh      # root ban ke andar
docker exec c env
docker attach c                   # main process ke stdin/stdout se judo; detach: Ctrl+P, Ctrl+Q
docker inspect c
docker inspect -f '{{.State.ExitCode}}' c
docker inspect -f '{{range .NetworkSettings.Networks}}{{.IPAddress}} {{end}}' c
docker inspect -f '{{json .Mounts}}' c
docker top c                      # processes
docker stats / docker stats --no-stream c
docker port c                     # port mappings
docker diff c                     # A=added C=changed D=deleted files
docker cp c:/path/file ./file     # container → host
docker cp ./file c:/path/         # host → container
docker update --memory 1g --memory-swap 1g --cpus 2 --restart unless-stopped c
docker wait c                     # exit hone tak block, exit code print
docker commit c img:debug         # container → image (sirf debugging; prod mein kabhi nahi, Dockerfile use karo)
docker export c > fs.tar          # container ka flat filesystem (layers/metadata nahi)
```

### Networks

```bash
docker network ls
docker network create akm-net
docker network create --driver bridge --subnet 172.30.0.0/16 akm-net2
docker network inspect akm-net
docker network connect akm-net c
docker network connect --alias db akm-net c    # extra DNS naam
docker network disconnect akm-net c
docker network rm akm-net
docker network prune
```

### Volumes

```bash
docker volume ls
docker volume create v
docker volume inspect v
docker volume rm v
docker volume prune               # unused volumes. DHYAN SE, data jaata hai
docker volume ls -f dangling=true
```

### Compose

```bash
docker compose up -d              # create + start (detached)
docker compose up -d --build      # pehle images rebuild
docker compose up -d --no-build   # sirf existing/pulled images
docker compose up -d --force-recreate
docker compose up -d --no-deps svc
docker compose up -d --scale ride-service=3      # tab fixed host port mat do
docker compose -f compose.yaml -f compose.prod.yaml up -d
docker compose config             # merged + interpolated YAML
docker compose ps / ps -a
docker compose logs -f svc / --tail 50
docker compose exec svc sh
docker compose run --rm svc <cmd>    # one-off container (migrations, scripts)
docker compose build svc / build --no-cache
docker compose pull / push
docker compose start / stop / restart svc
docker compose pause / unpause
docker compose top / images / port svc 8081
docker compose down               # containers + networks
docker compose down -v            # + volumes (data gaya)
docker compose down --rmi local   # + locally built images
docker compose watch              # file change pe auto sync/rebuild (develop.watch section chahiye)
```

### Registry

```bash
echo "$TOKEN" | docker login ghcr.io -u <user> --password-stdin
docker login                      # Docker Hub
docker logout ghcr.io
docker search nginx               # Docker Hub search
```

### Cleanup (disk bhara hai?)

```bash
docker system df
docker container prune
docker image prune -a
docker volume prune               # data jaata hai, soch ke
docker builder prune
docker system prune               # stopped containers + unused networks + dangling images + build cache
docker system prune -a --volumes  # NUCLEAR: sab kuch unused. Prod pe soch ke
```

### Security / extras

```bash
docker scout quickview app:1.0    # vulnerability summary
docker scout cves app:1.0         # CVE list
docker init                       # project detect karke Dockerfile/compose/.dockerignore scaffold
docker run --rm --read-only --tmpfs /tmp --cap-drop ALL -u 1000 app:1.0    # hardened run
```

### Dockerfile instructions (sab)

| Instruction | Kaam |
|---|---|
| `FROM image:tag AS name` | Base image / naya stage |
| `WORKDIR /app` | Working dir (create bhi karta hai) |
| `COPY src dst` / `COPY --from=stage` / `COPY --chown=akm:akm` | Files copy |
| `ADD` | COPY + tar extract + URL (avoid unless tar) |
| `RUN cmd` | Build time pe command, nayi layer |
| `RUN --mount=type=cache,target=/root/.m2` | BuildKit cache mount |
| `RUN --mount=type=secret,id=x` | Build-time secret, layer mein nahi |
| `ENV K=V` | Runtime + build env |
| `ARG K=default` | Sirf build-time variable |
| `EXPOSE 8080` | Documentation only |
| `USER akm` | Non-root user |
| `VOLUME /data` | Mount point declare (anonymous volume banata hai) |
| `ENTRYPOINT ["java","-jar","app.jar"]` | Main executable |
| `CMD ["--spring.profiles.active=prod"]` | Default args |
| `HEALTHCHECK CMD curl -f http://localhost:8080/actuator/health \|\| exit 1` | Image-level healthcheck |
| `LABEL org.opencontainers.image.source=...` | Metadata |
| `STOPSIGNAL SIGTERM` | Stop pe kaunsa signal |
| `SHELL ["/bin/bash","-c"]` | RUN ka default shell |
| `ONBUILD` | Child image build pe trigger (rare) |

---

## Top interview Q&A (SDE2 depth)

<details><summary>1. Docker image layers kya hain? Union filesystem / copy-on-write samjhao.</summary>

Image read-only layers ka stack hai. Har `RUN`/`COPY`/`ADD` ek layer, jo filesystem ka diff hai. Storage driver (overlay2) inhe merge karke ek filesystem dikhata hai. Container start pe upar ek writable layer lagti hai. Kisi lower-layer file ko modify karne pe woh pehle writable layer mein copy hoti hai (copy-on-write). Layers content-addressed (sha256) hain, isliye images ke beech share hoti hain. 10 Spring apps same JRE base pe = JRE layer disk pe ek baar.
</details>

<details><summary>2. Docker image size kaise kam karoge?</summary>

(1) Multi-stage: build tools final image mein nahi. (2) JDK ki jagah JRE base; aur aage distroless ya `jlink` custom runtime. (3) `.dockerignore`. (4) Ek `RUN` mein install + cleanup (`apt-get install ... && rm -rf /var/lib/apt/lists/*`), kyunki alag RUN mein delete karne se size kam nahi hota. (5) Layered jar, taaki pull/push mein sirf changed layer jaaye. (6) Alpine ke saath dhyan: musl libc hai, kuch native libs (Netty native, etc.) mein issue aa sakta hai.
</details>

<details><summary>3. Container mein app root ke roop mein chalane mein kya risk hai?</summary>

Container ka root default mein host ka root UID 0 hi hai (user namespace remapping off hai toh). Container escape vulnerability ya galat bind mount (`-v /:/host`) mein host compromise ho sakta hai. Fix: Dockerfile mein `USER` non-root, `--cap-drop ALL`, `--read-only`, `no-new-privileges`. Kubernetes mein `runAsNonRoot` enforce hota hai, toh root image wahan chalegi bhi nahi.
</details>

<details><summary>4. Ek container mein multiple processes (app + nginx + cron) chalana chahiye?</summary>

Generally nahi: ek container = ek concern. Alag containers mein alag scaling, alag logs, alag restart hote hain. Docker sirf PID 1 ko monitor karta hai; doosra process mar jaaye toh pata nahi chalega. Zaroori ho toh `supervisord`, par woh anti-pattern ka sign hai. Sidecar pattern (alag container, shared network/volume) behtar hai.
</details>

<details><summary>5. Dockerfile mein <code>RUN apt-get update</code> aur <code>RUN apt-get install</code> alag lines mein kyun nahi likhte?</summary>

Cache problem. `apt-get update` layer cached rahegi (purani package lists), aur baad mein install line badlo toh purani index se install hoga: stale ya 404. Hamesha `RUN apt-get update && apt-get install -y --no-install-recommends x && rm -rf /var/lib/apt/lists/*` ek hi layer mein.
</details>

<details><summary>6. Healthcheck aur readiness mein fark? Docker unhealthy container ko restart karta hai?</summary>

Plain Docker (aur Compose) **unhealthy container ko restart NAHI karta**. Restart policy sirf process exit pe kaam karti hai. Healthcheck status ko `depends_on: service_healthy`, Swarm aur monitoring use karte hain. Kubernetes mein alag concepts hain: liveness (fail → restart), readiness (fail → traffic band), startup. Spring actuator `/actuator/health/liveness` aur `/readiness` deta hai.
</details>

<details><summary>7. Docker logs kahan jaate hain? Production mein logging kaise karoge?</summary>

App ko **stdout/stderr** pe log karna chahiye, files mein nahi. Docker logging driver (default `json-file`) unhe `/var/lib/docker/containers/<id>/` mein store karta hai. Prod mein: rotation (`max-size`, `max-file`), aur central logging, jaise Loki/ELK pe ship karna (Promtail/Fluent Bit), ya `awslogs`/`gelf` drivers. JSON structured logs (Spring Boot 3.4+ mein `logging.structured.format.console=ecs`) parsing aasaan karte hain.
</details>

<details><summary>8. <code>docker run</code> karne pe andar kya hota hai (step by step)?</summary>

CLI → REST API → dockerd. Image local nahi hai toh registry se pull (manifest → layers). containerd → runc: namespaces create (pid, net, mnt...), cgroups apply, overlay filesystem mount (image layers + writable layer), network setup (veth pair bridge se, IP allocate, iptables rules for `-p`), phir ENTRYPOINT/CMD ko PID 1 ke roop mein exec.
</details>

<details><summary>9. Docker Compose aur Kubernetes mein kya fark hai? Kab kya?</summary>

Compose: single host, simple YAML, dev environments aur chhote prod (ek VPS). Kubernetes: multi-node cluster, self-healing (liveness pe restart, node fail pe reschedule), rolling deployments, autoscaling, service discovery, secrets, config maps. Tradeoff: K8s ki operational complexity bahut zyada hai. Startup ke shuru mein Compose on VPS theek hai; traffic aur team badhne pe managed K8s (EKS/GKE) ya ECS.
</details>

<details><summary>10. Zero-downtime deploy Compose ke saath possible hai?</summary>

Native nahi. `up -d` container ko stop karke naya banata hai, toh kuch seconds ka gap aata hai. Options: (1) do replicas + nginx upstream, ek-ek karke recreate (blue-green manually), (2) `docker rollout` plugin, (3) Swarm `update_config` with `order: start-first`, (4) proper solution: Kubernetes rolling update with readiness probes. Graceful shutdown + nginx retry se gap kam hota hai.
</details>

<details><summary>11. Build context kya hai, aur <code>.dockerignore</code> kyun matter karta hai?</summary>

`docker build <path>` us path ki saari files daemon ko bhejta hai (context). `.git`, `target/`, `node_modules` bhi chale gaye toh build slow hoga, aur `COPY . .` se secrets (`.env`) image mein aa sakte hain. Aur context mein badli koi bhi file `COPY . .` ka cache bust karti hai. `.dockerignore` teeno problems solve karta hai.
</details>

<details><summary>12. Image ko "reproducible" kaise banaoge?</summary>

Base image version pin (aur strict ho toh digest `@sha256`). Maven wrapper (fixed Maven version). Dependency versions lock (BOM / parent). Build CI mein, local mein nahi. `latest` kahin nahi. Same input = same image, aur deploy digest se.
</details>

<details><summary>13. Docker group mein user daalna safe kyun nahi hai?</summary>

Docker socket ka access = root access. `docker run -v /:/host -it alpine chroot /host` se host pe root shell mil jaata hai. Docker socket (`/var/run/docker.sock`) ko kabhi bhi kisi container mein mount mat karo, jab tak zaroori na ho (CI agents, Portainer). Alternative: rootless Docker ya Podman.
</details>

<details><summary>14. Container ka timezone / locale / file encoding issue kaise solve karoge?</summary>

Base images UTC pe hote hain. App level pe timezone explicit rakho (`ZoneId` / DB `timestamptz`). Container ka TZ chahiye toh `-e TZ=Asia/Kolkata` (tzdata installed hona chahiye; temurin images mein hai). Encoding: JDK 18+ mein default UTF-8 hai.
</details>

<details><summary>15. Spring Boot app container mein slow start hota hai. Kya optimize karoge?</summary>

`start_period` sahi rakho taaki healthcheck jaldi fail na ho. CPU limit bahut kam mat rakho (`--cpus 0.5` pe JIT aur GC slow hote hain, startup 3x ho sakta hai). Layered jar (extracted) fat jar se thoda tez start hota hai. Aur aage: Class Data Sharing (CDS/AppCDS, `-XX:SharedArchiveFile`), Spring AOT, ya GraalVM native image (ms mein startup, par build complex).
</details>

---

## Windows gotchas

| Problem | Fix |
|---|---|
| `mvnw: /bin/sh^M: bad interpreter` | CRLF line endings. Spring Initializr ka `.gitattributes` (`mvnw text eol=lf`) mat hatao. `git config --global core.autocrlf input` |
| Git Bash mein `-v "$(pwd)":/app` ajeeb path ban jaata hai | Git Bash path convert karta hai. `MSYS_NO_PATHCONV=1 docker run ...` lagao, ya PowerShell (`${PWD}`) / WSL terminal use karo |
| Docker Desktop memory kam | Docker Desktop → Settings → Resources (ya WSL2 ke liye `%UserProfile%\.wslconfig` mein `memory=8GB`) |
| Bind mount pe slow builds / file watching | Project WSL2 filesystem (`\\wsl$\Ubuntu\home\...`) mein rakho, `C:\` pe nahi |
| `host.docker.internal` | Docker Desktop pe kaam karta hai, Linux server pe nahi (`--add-host` chahiye) |

---

## Resume bullet

> Containerized a Spring Boot microservices stack (MongoDB, PostgreSQL, Redis, Nginx) using multi-stage Docker builds with layered jars and non-root runtime, cutting image size by ~X% and incremental rebuilds from Ys to Zs; orchestrated with Docker Compose (healthchecks, network segmentation, named volumes), tuned JVM container memory (`MaxRAMPercentage`) to eliminate OOMKills, and automated image build/push to GHCR via GitHub Actions with layer caching and SHA/semver tagging.

`X`, `Y`, `Z` apne Lesson 3 ke **asli numbers** se bharo. Interviewer poochega.

---

## Progress

Har lesson ke baad:

```bash
git add -A && git commit -m "lesson-N: <topic>"
```

aur `PROGRESS.md` mein date, kya bana, kaunse interview questions galat gaye, aur next step likho.
