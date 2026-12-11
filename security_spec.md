# StitchLedger Firestore Security Specification

## 1. Data Invariants

1. **Workshop Ownership**: Every workshop document has an immutable `ownerUid` and `ownerEmail` matching the authenticated creator (`request.auth.uid`, `request.auth.token.email`) with `email_verified == true`.
2. **Trusted RBAC Source of Truth**: User roles (`OWNER`, `SUPERVISOR`, `WORKER`) live exclusively in `/workshops/{workshopId}/members/{memberUid}` and `/workshopInvites/{inviteId}`. A user cannot self-assign or escalate a role; claiming a `SUPERVISOR` or `WORKER` membership requires an active, email-matched `/workshopInvites/{inviteId}` document whose `role` and `linkedWorkerId` match the created member document verbatim.
3. **Synchronous Revocation (Master Gate)**: All subcollection access under `/workshops/{workshopId}` validates `members/{request.auth.uid}.active == true`. Deactivating a member immediately revokes access across all workers, rates, production logs, and payments.
4. **Worker View-Only Isolation**: Users with role `WORKER` can never create, update, or delete any workshop records, cannot list other workers' PII (`phone`, `email`), and can only query (`get`/`list`) `production` and `payments` documents where `workerId == member.linkedWorkerId`.
5. **Financial Integrity**: Only `OWNER` can create, update, or delete `garmentRates` and `payments` (`ADVANCE`, `DEDUCTION`, `PAYOUT`). Supervisors can only read workers/rates and create/update/delete `production` entries.
6. **Temporal & Structural Integrity**: All `createdAt` and `updatedAt` timestamps must equal `request.time`. All document IDs match `^[a-zA-Z0-9_\-]+$` (1–128 chars), and all strings enforce strict `min`/`max` length bounds matching `firebase-blueprint.json`.

## 2. The "Dirty Dozen" Adversarial Payloads

1. **Unverified Email Spoof**: Write `/workshops/w1` with `email_verified: false` -> `PERMISSION_DENIED`.
2. **Self-Assigned Owner on Member Create**: Worker attempts to create `/workshops/w1/members/{uid}` with `role: "OWNER"` -> `PERMISSION_DENIED`.
3. **Role Escalation via Invite Claim**: Invited Worker claims invite with `role: "SUPERVISOR"` when invite specifies `role: "WORKER"` -> `PERMISSION_DENIED`.
4. **Shadow Field Injection**: Create `/workshops/w1/workers/wk1` with extra ghost field `isVerified: true` -> `PERMISSION_DENIED`.
5. **Cross-Worker PII Scraping**: Worker queries `list` on `/workshops/w1/workers` -> `PERMISSION_DENIED`.
6. **Cross-Worker Ledger Scraping**: Worker lists `/workshops/w1/production` without `where("workerId", "==", linkedWorkerId)` -> `PERMISSION_DENIED`.
7. **Worker Payroll Tampering**: Worker attempts to create `/workshops/w1/payments/p1` (`PAYOUT`) -> `PERMISSION_DENIED`.
8. **Supervisor Rate Manipulation**: Supervisor attempts to update `/workshops/w1/garmentRates/r1` (`ratePerPiece: 9999`) -> `PERMISSION_DENIED`.
9. **ID Poisoning**: Create `/workshops/w1/workers/{2KB_string}` -> `PERMISSION_DENIED`.
10. **Forged Timestamp**: Create `/workshops/w1/production/e1` with backdated `createdAt` (`!= request.time`) -> `PERMISSION_DENIED`.
11. **Orphaned Production Entry**: Supervisor logs production referencing a non-existent `workerId` or `garmentRateId` -> `PERMISSION_DENIED`.
12. **Immutable Field Mutation**: Supervisor updates `production/e1` attempting to reassign `workerId` or `loggedByUid` -> `PERMISSION_DENIED`.
