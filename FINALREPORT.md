# Bounty — Final Project Report

**Coursework Project:** Android Mobile Application Development  
**Application Name:** Bounty  
**Package ID:** `id.ac.binus.bounty`  
**Platform & Stack:** Android Native (Kotlin, XML Layouts, Material Components), Firebase Authentication, Cloud Firestore, Retrofit & Gson, Glide  
**Aligned Sustainable Development Goal:** SDG 8 — Decent Work and Economic Growth

---

## 1. Introduction

### 1.1 Background & Problem Statement

In today's digital economy, many individuals—especially students, freelancers, and young adults—look for flexible ways to earn extra income or rewards through short-term, manageable tasks. At the same time, individuals and communities often have small, everyday tasks or creative challenges they are willing to reward others for completing. Despite this mutual need, four core problems persist:

1. **Limited Earning Opportunities** — Not everyone has access to flexible, short-term income opportunities that fit around studies or existing commitments. Traditional freelance marketplaces often have high barriers to entry, complex onboarding, or focus only on specialized technical skills.
2. **Disconnected Demand & Supply** — People offering small tasks and people seeking rewards lack a dedicated, accessible platform to discover and connect with each other efficiently.
3. **Lack of Transparency** — Informal task arrangements frequently suffer from unclear requirements, unverified task completion, and a lack of structured approval or reward-tracking mechanisms, leading to mistrust between task posters and task completers.
4. **Limited Engagement** — Conventional task-based platforms often feel transactional and monotonous, lacking interactive, social, and gamified experiences that motivate sustained participation.

This creates a gap between people seeking earning opportunities and those willing to offer rewards for task completion. A structured, accessible, and engaging platform is needed to bridge this gap.

### 1.2 Proposed Solution: Bounty

**Bounty** is a native Android application designed to bridge this gap by turning everyday tasks into structured, rewarding, and gamified challenges. Built around a dual-role model, any registered user can act as both:

- **Challenge Creator:** Publishes a challenge with a clear title, description, mock reward amount, and deadline, then reviews submitted proof to approve or reject completion.
- **Challenge Hunter:** Browses open challenges, accepts a mission, completes it, submits photographic proof with a description, and earns mock rewards upon creator approval.

To maintain a safe academic MVP scope, all balances and rewards in Bounty operate as simulated **Demo Balances** (`Rp50.000` starting balance plus earned reward receipts) rather than real monetary transactions. Beyond the core challenge lifecycle (`OPEN` -> `ACCEPTED` -> `SUBMITTED` -> `COMPLETED`), Bounty incorporates a competitive leaderboard, social discovery, direct messaging, an Instagram-style challenge portfolio, dark mode, and an interactive mascot-guided onboarding walkthrough to solve the engagement gap.

---

## 2. SDG Justification

### 2.1 Alignment with SDG 8: Decent Work and Economic Growth

Bounty is aligned with **United Nations Sustainable Development Goal 8 (SDG 8): Decent Work and Economic Growth**, which aims to *"promote sustained, inclusive and sustainable economic growth, full and productive employment and decent work for all."*

While Bounty is implemented as a coursework MVP with simulated rewards, its core platform model directly demonstrates how mobile technology can lower barriers to micro-earning and foster a transparent, inclusive gig ecosystem:

| SDG 8 Target | Relevance to Bounty |
| :--- | :--- |
| **Target 8.3** — Promote development-oriented policies that support productive activities, decent job creation, entrepreneurship, creativity, and innovation. | Bounty lowers the barrier for everyday micro-entrepreneurship by allowing anyone with an Android smartphone to post or complete tasks without complex onboarding, middlemen, or formal prerequisites. |
| **Target 8.5** — Achieve full and productive employment and decent work for all, including young people, with equal pay for work of equal value. | The platform's dual-role architecture ensures inclusive access: students and young adults can participate flexibly on their own schedule, with reward values displayed upfront on every challenge card before acceptance. |
| **Target 8.6** — Substantially reduce the proportion of youth not in employment, education, or training. | By gamifying task completion through leaderboards, achievement portfolios, and social interaction, Bounty encourages productive engagement and helps users build a verifiable track record of completed tasks. |

### 2.2 How Bounty Addresses "Decent" and Fair Work Mechanics

"Decent work" requires more than just task availability—it requires **fairness, clarity, and accountability**:

- **Upfront Terms:** Every challenge clearly states its scope, deadline, and reward before a hunter commits.
- **Single-Hunter Exclusivity:** Atomic Cloud Firestore transactions ensure only one hunter can hold an active challenge at a time, preventing wasted unpaid effort from multiple people competing on the same task without guarantee.
- **Verifiable Proof & Fair Resubmission:** Hunters submit photographic proof and a written description. If a creator rejects a submission, the challenge returns to `ACCEPTED` rather than terminating, allowing the hunter to clarify and resubmit.
- **Immutable Reward Receipts:** Upon approval, the system atomically marks the challenge `COMPLETED` and writes a unique `rewardReceipt` tied to the challenge ID, preventing duplicate payouts or lost credits.

---

## 3. Features Overview

### 3.1 Technical Architecture Summary

- **Frontend:** Native Android built with Kotlin, XML Layouts, Material Design 3 Components, and `RecyclerView` with custom adapters.
- **Backend & Persistence:** Firebase Authentication (Email/Password and Google Sign-In) and Cloud Firestore (`users`, `challenges`, `proofs`, `rewardReceipts`, `friends`, and `chats` collections) backed by Firestore Security Rules and atomic transactions. Local caching is handled via `SharedPreferences` (session & social cache), while a legacy Room database schema is retained for reference.
- **External API Integration:** Retrofit + Gson consuming the **Random User API** (`https://randomuser.me/api/?results=10`) to populate demo community profiles and avatars with loading states, error handling, retry support, and local fallback data.
- **Media & Motion:** Glide for image rendering, on-device JPEG compression for proof uploads, and custom GPU-accelerated view transitions (`ViewMotion`).

### 3.2 Core & Supporting Features

1. **Animated Splash Screen & Unified Authentication (`SplashActivity`, `LoginActivity`, `RegisterActivity`)**
   - Indigo mascot splash screen with an upward vertical slide transition.
   - Unified Login and Sign Up experience featuring smooth `ChangeBounds` morphing transitions, Email/Password authentication, and Google Sign-In via Firebase Authentication.
   - Automatic profile initialization in Cloud Firestore (`users/{uid}`) with an initial `Rp50.000` Demo Balance.

2. **Home Feed & Demo Balance Dashboard (`MainActivity` — Home Tab)**
   - Displays the user's live **Demo Balance** (calculated as initial demo balance + sum of approved reward receipts) alongside quick-access **Find Friends** and **Chat** actions.
   - Lists open and active challenges with creator info, reward amount, deadline, and status badges.
   - Integrates **Random User API** demo profiles with graceful fallback when offline or when the external API is unreachable.

3. **Create Challenge (`MainActivity` — Create Tab)**
   - Validated creation form for title, description, reward amount (`> 0`), and deadline (with a native `DatePickerDialog`).
   - Publishes new challenges directly to Cloud Firestore with status `OPEN`.

4. **Challenge Detail, Accept & Cancel Flow (`ChallengeDetailActivity`)**
   - Displays full mission details, creator info, reward typography, deadline, and current status.
   - Prevents creators from accepting their own challenges.
   - Hunters can accept `OPEN` challenges (triggering a full-screen mascot celebration modal) or cancel an accepted challenge if needed.

5. **Proof Submission with On-Device Compression (`SubmitProofActivity`)**
   - Assigned hunters pick a photo from their device and attach a completion description.
   - Images are compressed on-device to stay strictly under **512 KiB** and stored as Firestore bytes (`imageData`), enabling reliable cloud proof storage within Firebase's Spark (free) tier without requiring Firebase Storage.
   - Transitions challenge status atomically from `ACCEPTED` to `SUBMITTED`.

6. **Proof Review & Atomic Mock Reward Settlement (`ReviewProofActivity`)**
   - Creators inspect the submitted proof photo and description.
   - **Approve:** Atomically sets proof to `APPROVED`, challenge to `COMPLETED`, and creates a unique `users/{uid}/rewardReceipts/{challengeId}` document that updates the hunter's Demo Balance.
   - **Reject:** Sets proof to `REJECTED` and returns the challenge to `ACCEPTED` so the hunter can resubmit updated proof.

7. **My Challenges Management (`MainActivity` — My Challenges Tab)**
   - Organized into **Created (Own)** and **Joined** tabs with real-time search filtering so users can track both roles effortlessly.

8. **Gamified Leaderboard (`MainActivity` — Leaderboard Tab)**
   - Edge-to-edge hero header featuring the Bounty mascot and toggleable rankings for **Top Creators** and **Top Hunters**, driving friendly competition and sustained engagement.

9. **Social Discovery & Direct Messaging (`FindFriendsActivity`, `ChatListActivity`, `ChatRoomActivity`, `UserProfileActivity`)**
   - Search and follow/add friends across the Bounty user directory.
   - View public user profiles and exchange direct messages in dedicated chat rooms, backed by Firestore with local `SharedPreferences` mirroring for offline responsiveness.

10. **Instagram-Style Profile Portfolio, Dark Mode & Interactive Tutorial (`MainActivity` — Profile Tab, `AppTutorialController`)**
    - Displays user stats, Demo Balance, and a visual portfolio grid of created and completed challenges.
    - Settings bottom sheet with Dark Mode / Light Mode support, logout, and tutorial replay.
    - **12-Step Interactive Mascot Walkthrough:** Guides first-time users across every tab and key action using spotlight overlays (`AppTutorialOverlay`).

---

## 4. Screenshots

> *[Placeholder: Insert application screenshots below before exporting to Docs/PDF.]*

### 4.1 Onboarding & Authentication
- **Figure 1 — Splash Screen:** `[Insert Screenshot Here]`
- **Figure 2 — Login & Sign Up Screen:** `[Insert Screenshot Here]`
- **Figure 3 — Interactive Mascot Walkthrough:** `[Insert Screenshot Here]`

### 4.2 Core Challenge Lifecycle
- **Figure 4 — Home Challenge Feed & Demo Balance:** `[Insert Screenshot Here]`
- **Figure 5 — Create Challenge Form:** `[Insert Screenshot Here]`
- **Figure 6 — Challenge Detail & Accept Celebration Modal:** `[Insert Screenshot Here]`
- **Figure 7 — Submit Proof Screen:** `[Insert Screenshot Here]`
- **Figure 8 — Review Proof (Approve / Reject) Screen:** `[Insert Screenshot Here]`

### 4.3 Engagement, Social & Profile
- **Figure 9 — My Challenges (Created & Joined):** `[Insert Screenshot Here]`
- **Figure 10 — Leaderboard (Top Creators & Hunters):** `[Insert Screenshot Here]`
- **Figure 11 — Find Friends & Direct Chat:** `[Insert Screenshot Here]`
- **Figure 12 — Profile Portfolio & Dark Mode:** `[Insert Screenshot Here]`

---

## 5. Challenges & Learning

### 5.1 Technical Challenges Encountered

1. **Proof Image Storage on Firebase Spark (Free) Plan**
   - *Challenge:* Firebase Storage required upgrading to the paid Blaze plan, returning HTTP 404 errors during initial cloud verification.
   - *Solution:* Implemented on-device image compression capping proof photos at 512 KiB and storing them directly as Firestore byte blobs (`imageData`) inside proof subcollection documents (well within Firestore's 1 MiB document limit), enforced by Firestore Security Rules.

2. **Preventing Race Conditions & Duplicate Reward Credits**
   - *Challenge:* Concurrent challenge acceptance or repeated proof approval taps could assign multiple hunters to one challenge or credit the same mock reward twice.
   - *Solution:* Wrapped accept, submit, and review operations inside atomic Firestore transactions and keyed each reward receipt by `challengeId` (`users/{uid}/rewardReceipts/{challengeId}`), guaranteeing single-hunter ownership and idempotent reward settlement.

3. **Java-to-Kotlin Migration & Build Tooling (KSP / Room)**
   - *Challenge:* Migrating the codebase to Kotlin initially broke Room's annotation processing (`AppDatabase_Impl` generation), causing database-dependent instrumentation tests to fail.
   - *Solution:* Configured Kotlin Symbol Processing (KSP) cleanly in Gradle and separated active cloud repositories (`FirebaseAccountRepository`, `FirebaseBountyRepository`, `FirebaseSocialRepository`) from the legacy Room layer.

4. **External API Reliability & Offline Resilience**
   - *Challenge:* Relying on a live public API (`randomuser.me`) introduced risks of timeouts, HTTP 503 errors, or offline crashes during demonstrations.
   - *Solution:* Built explicit loading, error, retry, and local fallback states for the Random User API, and mirrored social/friend data to `SharedPreferences` so the UI remains responsive even when network conditions fluctuate.

5. **UI Polish, Edge-to-Edge System Bars & Motion Performance**
   - *Challenge:* Floating bottom navigation bars, status bar insets, dark mode surface contrast, and tab-switch layout re-inflation initially caused visual glitches and minor tap lag.
   - *Solution:* Implemented dedicated window-inset handling (`ScreenInsets`), GPU-layered transitions (`ViewMotion`), `drawable-nodpi` mascot asset optimization, and dedicated night-mode color tokens for consistent contrast.

6. **Automated Instrumentation Testing & Emulator Stability**
   - *Challenge:* Legacy mock-session tests broke after introducing Firebase Authentication, and prolonged emulator runs occasionally triggered renderer ANRs or flaky `DocumentsUI` coordinate taps.
   - *Solution:* Introduced isolated test builds (`id.ac.binus.bounty.testing`) with opt-in Firebase Emulator Suite routing (`-PbountyFirebaseEmulator=true`), accessibility-based file-picker selection, and focused end-to-end cloud flow tests verifying full creator/hunter lifecycles and process restarts.

### 5.2 Key Learnings

- **Transaction-Driven Data Modeling:** Designing Firestore schemas around atomic state transitions and Security Rules is essential for integrity—even in an MVP with mock currency.
- **Pragmatic Architecture Under Constraints:** Working within free-tier infrastructure (Firebase Spark) taught us to design creative, compliant engineering workarounds like bounded on-device image compression.
- **User Experience Drives Engagement:** Technical functionality alone does not solve the engagement gap; cohesive visual hierarchy, dark mode support, smooth micro-interactions, social features, and guided onboarding turn a basic CRUD app into a compelling product.
- **Verification Discipline:** Testing against local Firebase emulators and real process restarts caught edge cases early without polluting production data.
