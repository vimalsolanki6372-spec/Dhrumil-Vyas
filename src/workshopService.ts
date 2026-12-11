import { User } from 'firebase/auth';
import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  limit,
  onSnapshot,
  query,
  serverTimestamp,
  setDoc,
  Timestamp,
  Unsubscribe,
  updateDoc,
  where,
  writeBatch,
} from 'firebase/firestore';
import { db, handleFirestoreError, OperationType } from './firebase';
import {
  BackupSnapshot,
  GarmentRate,
  PaymentMethod,
  PaymentTransaction,
  PaymentType,
  ProductionEntry,
  UserRole,
  WorkerProfile,
  Workshop,
  WorkshopInvite,
  WorkshopMember,
} from './types';

function clampStr(val: string | undefined | null, maxLen: number): string {
  return (val ?? '').trim().slice(0, maxLen);
}

function toMillis(ts: unknown): number {
  if (ts instanceof Timestamp) return ts.toMillis();
  if (ts && typeof ts === 'object' && 'seconds' in ts) {
    const s = (ts as { seconds: number }).seconds;
    return s * 1000;
  }
  return Date.now();
}

function generateInviteCode(): string {
  const chars = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  let out = '';
  for (let i = 0; i < 8; i++) {
    out += chars[Math.floor(Math.random() * chars.length)];
  }
  return out;
}

function sanitizeInviteCode(code: string | undefined): string {
  const cleaned = (code ?? '').toUpperCase().replace(/[^A-Z0-9]/g, '').slice(0, 16);
  return cleaned.length >= 6 ? cleaned : generateInviteCode();
}

function mapWorkshop(id: string, data: Record<string, unknown>): Workshop {
  return {
    id,
    name: String(data.name ?? 'My Workshop'),
    currencySymbol: String(data.currencySymbol ?? '₹'),
    ownerUid: String(data.ownerUid ?? ''),
    ownerEmail: String(data.ownerEmail ?? ''),
    inviteCode: String(data.inviteCode ?? ''),
    lastBackupIso: String(data.lastBackupIso ?? ''),
  };
}

function mapMember(data: Record<string, unknown>): WorkshopMember {
  return {
    uid: String(data.uid ?? ''),
    workshopId: String(data.workshopId ?? ''),
    email: String(data.email ?? ''),
    displayName: String(data.displayName ?? ''),
    role: (data.role as UserRole) ?? 'WORKER',
    linkedWorkerId: String(data.linkedWorkerId ?? ''),
    inviteId: String(data.inviteId ?? ''),
    active: Boolean(data.active),
  };
}

function mapInvite(id: string, data: Record<string, unknown>): WorkshopInvite {
  return {
    id,
    workshopId: String(data.workshopId ?? ''),
    workshopName: String(data.workshopName ?? ''),
    ownerUid: String(data.ownerUid ?? ''),
    email: String(data.email ?? ''),
    displayName: String(data.displayName ?? ''),
    role: (data.role as 'SUPERVISOR' | 'WORKER') ?? 'WORKER',
    linkedWorkerId: String(data.linkedWorkerId ?? ''),
    active: Boolean(data.active),
  };
}

function mapWorker(id: string, data: Record<string, unknown>): WorkerProfile {
  return {
    id,
    workshopId: String(data.workshopId ?? ''),
    name: String(data.name ?? ''),
    phone: String(data.phone ?? ''),
    skillCategory: String(data.skillCategory ?? 'Tailor'),
    email: String(data.email ?? ''),
    active: Boolean(data.active),
  };
}

function mapRate(id: string, data: Record<string, unknown>): GarmentRate {
  return {
    id,
    workshopId: String(data.workshopId ?? ''),
    garmentName: String(data.garmentName ?? ''),
    operationLabel: String(data.operationLabel ?? 'Full Stitch'),
    ratePerPiece: Number(data.ratePerPiece ?? 0),
    active: Boolean(data.active),
  };
}

function mapProduction(id: string, data: Record<string, unknown>): ProductionEntry {
  return {
    id,
    workshopId: String(data.workshopId ?? ''),
    workerId: String(data.workerId ?? ''),
    workerName: String(data.workerName ?? ''),
    garmentRateId: String(data.garmentRateId ?? ''),
    garmentName: String(data.garmentName ?? ''),
    piecesCount: Number(data.piecesCount ?? 0),
    unitRate: Number(data.unitRate ?? 0),
    totalAmount: Number(data.totalAmount ?? 0),
    batchNote: String(data.batchNote ?? ''),
    workDate: String(data.workDate ?? ''),
    loggedByUid: String(data.loggedByUid ?? ''),
    loggedByName: String(data.loggedByName ?? ''),
    createdAtMillis: toMillis(data.createdAt),
  };
}

function mapPayment(id: string, data: Record<string, unknown>): PaymentTransaction {
  return {
    id,
    workshopId: String(data.workshopId ?? ''),
    workerId: String(data.workerId ?? ''),
    workerName: String(data.workerName ?? ''),
    type: (data.type as PaymentType) ?? 'PAYOUT',
    amount: Number(data.amount ?? 0),
    paymentMethod: (data.paymentMethod as PaymentMethod) ?? 'CASH',
    note: String(data.note ?? ''),
    transactionDate: String(data.transactionDate ?? ''),
    recordedByUid: String(data.recordedByUid ?? ''),
    recordedByName: String(data.recordedByName ?? ''),
    createdAtMillis: toMillis(data.createdAt),
  };
}

export interface SessionResolution {
  status: 'READY' | 'ONBOARDING';
  workshop?: Workshop;
  member?: WorkshopMember;
  invites: WorkshopInvite[];
}

async function ensureUserProfile(user: User, activeWorkshopId: string): Promise<void> {
  const userRef = doc(db, 'users', user.uid);
  const path = `users/${user.uid}`;
  const displayName = clampStr(user.displayName || user.email || 'Workshop User', 100) || 'Workshop User';
  const email = clampStr(user.email, 200);
  try {
    const snap = await getDoc(userRef);
    if (!snap.exists()) {
      await setDoc(userRef, {
        uid: user.uid,
        email,
        displayName,
        activeWorkshopId,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    } else if (snap.data().activeWorkshopId !== activeWorkshopId || snap.data().displayName !== displayName) {
      await updateDoc(userRef, {
        displayName,
        activeWorkshopId,
        updatedAt: serverTimestamp(),
      });
    }
  } catch (err) {
    handleFirestoreError(err, OperationType.WRITE, path);
  }
}

export async function resolveUserSession(user: User): Promise<SessionResolution> {
  const userPath = `users/${user.uid}`;
  let activeWorkshopId = '';
  try {
    const userSnap = await getDoc(doc(db, 'users', user.uid));
    if (userSnap.exists()) {
      activeWorkshopId = String(userSnap.data().activeWorkshopId ?? '');
    } else {
      await ensureUserProfile(user, '');
    }
  } catch (err) {
    handleFirestoreError(err, OperationType.GET, userPath);
  }

  if (activeWorkshopId) {
    try {
      const [wsSnap, memSnap] = await Promise.all([
        getDoc(doc(db, 'workshops', activeWorkshopId)),
        getDoc(doc(db, 'workshops', activeWorkshopId, 'members', user.uid)),
      ]);
      if (wsSnap.exists() && memSnap.exists() && memSnap.data().active === true) {
        return {
          status: 'READY',
          workshop: mapWorkshop(wsSnap.id, wsSnap.data()),
          member: mapMember(memSnap.data()),
          invites: [],
        };
      }
    } catch {
      // Membership may have been revoked or workshop deleted; fall through to onboarding / invites
    }
  }

  // Also check if the user owns any workshop directly
  try {
    const ownedSnap = await getDocs(
      query(collection(db, 'workshops'), where('ownerUid', '==', user.uid), limit(5))
    );
    if (!ownedSnap.empty) {
      const wsDoc = ownedSnap.docs[0];
      const memSnap = await getDoc(doc(db, 'workshops', wsDoc.id, 'members', user.uid));
      if (memSnap.exists() && memSnap.data().active === true) {
        await ensureUserProfile(user, wsDoc.id);
        return {
          status: 'READY',
          workshop: mapWorkshop(wsDoc.id, wsDoc.data()),
          member: mapMember(memSnap.data()),
          invites: [],
        };
      }
    }
  } catch (err) {
    handleFirestoreError(err, OperationType.LIST, 'workshops');
  }

  // Fetch pending invites for the authenticated user's email
  const email = (user.email ?? '').trim();
  const invites: WorkshopInvite[] = [];
  if (email) {
    try {
      const invSnap = await getDocs(
        query(collection(db, 'workshopInvites'), where('email', '==', email.toLowerCase()), limit(20))
      );
      invSnap.forEach((d) => {
        const mapped = mapInvite(d.id, d.data());
        if (mapped.active) invites.push(mapped);
      });
    } catch (err) {
      handleFirestoreError(err, OperationType.LIST, 'workshopInvites');
    }
  }

  return { status: 'ONBOARDING', invites };
}

export async function createWorkshop(
  user: User,
  rawName: string,
  rawCurrency: string
): Promise<{ workshop: Workshop; member: WorkshopMember }> {
  const name = clampStr(rawName, 100);
  if (!name) throw new Error('Workshop name is required.');
  const currencySymbol = clampStr(rawCurrency || '₹', 8) || '₹';
  const email = clampStr(user.email, 200);
  if (!email) throw new Error('Verified Google account email is required.');

  const workshopId = crypto.randomUUID();
  const inviteCode = generateInviteCode();
  const displayName = clampStr(user.displayName || email, 100) || 'Owner';

  try {
    await setDoc(doc(db, 'workshops', workshopId), {
      id: workshopId,
      name,
      currencySymbol,
      ownerUid: user.uid,
      ownerEmail: email,
      inviteCode,
      lastBackupIso: '',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  } catch (err) {
    handleFirestoreError(err, OperationType.CREATE, `workshops/${workshopId}`);
  }

  try {
    await setDoc(doc(db, 'workshops', workshopId, 'members', user.uid), {
      uid: user.uid,
      workshopId,
      email,
      displayName,
      role: 'OWNER',
      linkedWorkerId: '',
      inviteId: '',
      active: true,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  } catch (err) {
    handleFirestoreError(err, OperationType.CREATE, `workshops/${workshopId}/members/${user.uid}`);
  }

  await ensureUserProfile(user, workshopId);

  return {
    workshop: {
      id: workshopId,
      name,
      currencySymbol,
      ownerUid: user.uid,
      ownerEmail: email,
      inviteCode,
      lastBackupIso: '',
    },
    member: {
      uid: user.uid,
      workshopId,
      email,
      displayName,
      role: 'OWNER',
      linkedWorkerId: '',
      inviteId: '',
      active: true,
    },
  };
}

export async function acceptInvite(
  user: User,
  invite: WorkshopInvite
): Promise<{ workshop: Workshop; member: WorkshopMember }> {
  const email = clampStr(user.email, 200);
  const displayName = clampStr(user.displayName || invite.displayName || email, 100) || 'Member';
  const memPath = `workshops/${invite.workshopId}/members/${user.uid}`;

  try {
    await setDoc(doc(db, 'workshops', invite.workshopId, 'members', user.uid), {
      uid: user.uid,
      workshopId: invite.workshopId,
      email,
      displayName,
      role: invite.role,
      linkedWorkerId: invite.linkedWorkerId,
      inviteId: invite.id,
      active: true,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  } catch (err) {
    handleFirestoreError(err, OperationType.CREATE, memPath);
  }

  await ensureUserProfile(user, invite.workshopId);

  try {
    const wsSnap = await getDoc(doc(db, 'workshops', invite.workshopId));
    if (!wsSnap.exists()) throw new Error('Workshop no longer exists.');
    return {
      workshop: mapWorkshop(wsSnap.id, wsSnap.data()),
      member: {
        uid: user.uid,
        workshopId: invite.workshopId,
        email,
        displayName,
        role: invite.role,
        linkedWorkerId: invite.linkedWorkerId,
        inviteId: invite.id,
        active: true,
      },
    };
  } catch (err) {
    handleFirestoreError(err, OperationType.GET, `workshops/${invite.workshopId}`);
  }
}

export function subscribeWorkshop(
  workshopId: string,
  onData: (workshop: Workshop | null) => void
): Unsubscribe {
  const path = `workshops/${workshopId}`;
  return onSnapshot(
    doc(db, 'workshops', workshopId),
    (snap) => {
      onData(snap.exists() ? mapWorkshop(snap.id, snap.data()) : null);
    },
    (err) => handleFirestoreError(err, OperationType.GET, path)
  );
}

export function subscribeWorkers(
  workshopId: string,
  role: UserRole,
  linkedWorkerId: string,
  onData: (workers: WorkerProfile[]) => void
): Unsubscribe {
  if (role === 'WORKER') {
    if (!linkedWorkerId) {
      onData([]);
      return () => {};
    }
    const path = `workshops/${workshopId}/workers/${linkedWorkerId}`;
    return onSnapshot(
      doc(db, 'workshops', workshopId, 'workers', linkedWorkerId),
      (snap) => {
        onData(snap.exists() ? [mapWorker(snap.id, snap.data())] : []);
      },
      (err) => handleFirestoreError(err, OperationType.GET, path)
    );
  }

  const path = `workshops/${workshopId}/workers`;
  return onSnapshot(
    query(collection(db, 'workshops', workshopId, 'workers'), limit(300)),
    (snap) => {
      const list = snap.docs.map((d) => mapWorker(d.id, d.data()));
      list.sort((a, b) => a.name.localeCompare(b.name));
      onData(list);
    },
    (err) => handleFirestoreError(err, OperationType.LIST, path)
  );
}

export function subscribeGarmentRates(
  workshopId: string,
  onData: (rates: GarmentRate[]) => void
): Unsubscribe {
  const path = `workshops/${workshopId}/garmentRates`;
  return onSnapshot(
    query(collection(db, 'workshops', workshopId, 'garmentRates'), limit(300)),
    (snap) => {
      const list = snap.docs.map((d) => mapRate(d.id, d.data()));
      list.sort((a, b) => a.garmentName.localeCompare(b.garmentName));
      onData(list);
    },
    (err) => handleFirestoreError(err, OperationType.LIST, path)
  );
}

export function subscribeProduction(
  workshopId: string,
  role: UserRole,
  linkedWorkerId: string,
  onData: (entries: ProductionEntry[]) => void
): Unsubscribe {
  const path = `workshops/${workshopId}/production`;
  if (role === 'WORKER' && !linkedWorkerId) {
    onData([]);
    return () => {};
  }

  const q =
    role === 'WORKER'
      ? query(
          collection(db, 'workshops', workshopId, 'production'),
          where('workerId', '==', linkedWorkerId),
          limit(500)
        )
      : query(collection(db, 'workshops', workshopId, 'production'), limit(500));

  return onSnapshot(
    q,
    (snap) => {
      const list = snap.docs.map((d) => mapProduction(d.id, d.data()));
      list.sort(
        (a, b) =>
          b.workDate.localeCompare(a.workDate) || b.createdAtMillis - a.createdAtMillis
      );
      onData(list);
    },
    (err) => handleFirestoreError(err, OperationType.LIST, path)
  );
}

export function subscribePayments(
  workshopId: string,
  role: UserRole,
  linkedWorkerId: string,
  onData: (payments: PaymentTransaction[]) => void
): Unsubscribe {
  const path = `workshops/${workshopId}/payments`;
  if (role === 'WORKER' && !linkedWorkerId) {
    onData([]);
    return () => {};
  }

  const q =
    role === 'WORKER'
      ? query(
          collection(db, 'workshops', workshopId, 'payments'),
          where('workerId', '==', linkedWorkerId),
          limit(500)
        )
      : query(collection(db, 'workshops', workshopId, 'payments'), limit(500));

  return onSnapshot(
    q,
    (snap) => {
      const list = snap.docs.map((d) => mapPayment(d.id, d.data()));
      list.sort(
        (a, b) =>
          b.transactionDate.localeCompare(a.transactionDate) ||
          b.createdAtMillis - a.createdAtMillis
      );
      onData(list);
    },
    (err) => handleFirestoreError(err, OperationType.LIST, path)
  );
}

export function subscribeMembers(
  workshopId: string,
  onData: (members: WorkshopMember[]) => void
): Unsubscribe {
  const path = `workshops/${workshopId}/members`;
  return onSnapshot(
    query(collection(db, 'workshops', workshopId, 'members'), limit(100)),
    (snap) => {
      const list = snap.docs.map((d) => mapMember(d.data()));
      list.sort((a, b) => a.displayName.localeCompare(b.displayName));
      onData(list);
    },
    (err) => handleFirestoreError(err, OperationType.LIST, path)
  );
}

export function subscribeInvites(
  workshopId: string,
  ownerUid: string,
  onData: (invites: WorkshopInvite[]) => void
): Unsubscribe {
  const path = 'workshopInvites';
  return onSnapshot(
    query(collection(db, 'workshopInvites'), where('ownerUid', '==', ownerUid), limit(100)),
    (snap) => {
      const list = snap.docs
        .map((d) => mapInvite(d.id, d.data()))
        .filter((inv) => inv.workshopId === workshopId);
      list.sort((a, b) => a.email.localeCompare(b.email));
      onData(list);
    },
    (err) => handleFirestoreError(err, OperationType.LIST, path)
  );
}

export async function saveWorker(
  workshopId: string,
  worker: Omit<WorkerProfile, 'id' | 'workshopId'> & { id?: string }
): Promise<string> {
  const id = worker.id || crypto.randomUUID();
  const path = `workshops/${workshopId}/workers/${id}`;
  const ref = doc(db, 'workshops', workshopId, 'workers', id);
  const name = clampStr(worker.name, 100);
  const skillCategory = clampStr(worker.skillCategory || 'Tailor', 60) || 'Tailor';
  const phone = clampStr(worker.phone, 24);
  const email = clampStr(worker.email, 200).toLowerCase();

  if (!name) throw new Error('Worker name is required.');

  try {
    if (worker.id) {
      await updateDoc(ref, {
        name,
        phone,
        skillCategory,
        email,
        active: worker.active,
        updatedAt: serverTimestamp(),
      });
    } else {
      await setDoc(ref, {
        id,
        workshopId,
        name,
        phone,
        skillCategory,
        email,
        active: worker.active,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    }
    return id;
  } catch (err) {
    handleFirestoreError(
      err,
      worker.id ? OperationType.UPDATE : OperationType.CREATE,
      path
    );
  }
}

export async function saveGarmentRate(
  workshopId: string,
  rate: Omit<GarmentRate, 'id' | 'workshopId'> & { id?: string }
): Promise<string> {
  const id = rate.id || crypto.randomUUID();
  const path = `workshops/${workshopId}/garmentRates/${id}`;
  const ref = doc(db, 'workshops', workshopId, 'garmentRates', id);
  const garmentName = clampStr(rate.garmentName, 100);
  const operationLabel = clampStr(rate.operationLabel || 'Full Stitch', 80) || 'Full Stitch';
  const ratePerPiece = Math.round(Number(rate.ratePerPiece) * 100) / 100;

  if (!garmentName) throw new Error('Garment name is required.');
  if (!Number.isFinite(ratePerPiece) || ratePerPiece < 0 || ratePerPiece > 1000000) {
    throw new Error('Enter a valid piece rate.');
  }

  try {
    if (rate.id) {
      await updateDoc(ref, {
        garmentName,
        operationLabel,
        ratePerPiece,
        active: rate.active,
        updatedAt: serverTimestamp(),
      });
    } else {
      await setDoc(ref, {
        id,
        workshopId,
        garmentName,
        operationLabel,
        ratePerPiece,
        active: rate.active,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    }
    return id;
  } catch (err) {
    handleFirestoreError(
      err,
      rate.id ? OperationType.UPDATE : OperationType.CREATE,
      path
    );
  }
}

export async function logProductionEntry(
  workshopId: string,
  user: User,
  member: WorkshopMember,
  input: {
    worker: WorkerProfile;
    rate: GarmentRate;
    piecesCount: number;
    workDate: string;
    batchNote: string;
  }
): Promise<string> {
  const id = crypto.randomUUID();
  const path = `workshops/${workshopId}/production/${id}`;
  const pieces = Math.floor(Number(input.piecesCount));
  if (!Number.isFinite(pieces) || pieces < 1 || pieces > 100000) {
    throw new Error('Pieces count must be between 1 and 100,000.');
  }
  const unitRate = Number(input.rate.ratePerPiece);
  const totalAmount = Math.round(pieces * unitRate * 100) / 100;
  const loggedByName = clampStr(member.displayName || user.displayName || user.email, 100) || 'Supervisor';

  try {
    await setDoc(doc(db, 'workshops', workshopId, 'production', id), {
      id,
      workshopId,
      workerId: input.worker.id,
      workerName: clampStr(input.worker.name, 100),
      garmentRateId: input.rate.id,
      garmentName: clampStr(
        `${input.rate.garmentName} (${input.rate.operationLabel})`,
        100
      ),
      piecesCount: pieces,
      unitRate,
      totalAmount,
      batchNote: clampStr(input.batchNote, 200),
      workDate: input.workDate,
      loggedByUid: user.uid,
      loggedByName,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    return id;
  } catch (err) {
    handleFirestoreError(err, OperationType.CREATE, path);
  }
}

export async function updateProductionEntry(
  workshopId: string,
  entry: ProductionEntry,
  piecesCount: number,
  workDate: string,
  batchNote: string
): Promise<void> {
  const path = `workshops/${workshopId}/production/${entry.id}`;
  const pieces = Math.floor(Number(piecesCount));
  if (!Number.isFinite(pieces) || pieces < 1 || pieces > 100000) {
    throw new Error('Pieces count must be between 1 and 100,000.');
  }
  const totalAmount = Math.round(pieces * entry.unitRate * 100) / 100;

  try {
    await updateDoc(doc(db, 'workshops', workshopId, 'production', entry.id), {
      piecesCount: pieces,
      totalAmount,
      batchNote: clampStr(batchNote, 200),
      workDate,
      updatedAt: serverTimestamp(),
    });
  } catch (err) {
    handleFirestoreError(err, OperationType.UPDATE, path);
  }
}

export async function deleteProductionEntry(workshopId: string, entryId: string): Promise<void> {
  const path = `workshops/${workshopId}/production/${entryId}`;
  try {
    await deleteDoc(doc(db, 'workshops', workshopId, 'production', entryId));
  } catch (err) {
    handleFirestoreError(err, OperationType.DELETE, path);
  }
}

export async function recordPaymentTransaction(
  workshopId: string,
  user: User,
  member: WorkshopMember,
  input: {
    worker: WorkerProfile;
    type: PaymentType;
    amount: number;
    paymentMethod: PaymentMethod;
    transactionDate: string;
    note: string;
  }
): Promise<string> {
  const id = crypto.randomUUID();
  const path = `workshops/${workshopId}/payments/${id}`;
  const amount = Math.round(Number(input.amount) * 100) / 100;
  if (!Number.isFinite(amount) || amount <= 0 || amount > 100000000) {
    throw new Error('Enter a payment amount greater than zero.');
  }
  const recordedByName = clampStr(member.displayName || user.displayName || user.email, 100) || 'Owner';

  try {
    await setDoc(doc(db, 'workshops', workshopId, 'payments', id), {
      id,
      workshopId,
      workerId: input.worker.id,
      workerName: clampStr(input.worker.name, 100),
      type: input.type,
      amount,
      paymentMethod: input.paymentMethod,
      note: clampStr(input.note, 200),
      transactionDate: input.transactionDate,
      recordedByUid: user.uid,
      recordedByName,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    return id;
  } catch (err) {
    handleFirestoreError(err, OperationType.CREATE, path);
  }
}

export async function deletePaymentTransaction(
  workshopId: string,
  paymentId: string
): Promise<void> {
  const path = `workshops/${workshopId}/payments/${paymentId}`;
  try {
    await deleteDoc(doc(db, 'workshops', workshopId, 'payments', paymentId));
  } catch (err) {
    handleFirestoreError(err, OperationType.DELETE, path);
  }
}

export async function createOrUpdateInvite(
  workshop: Workshop,
  ownerUid: string,
  input: {
    email: string;
    displayName: string;
    role: 'SUPERVISOR' | 'WORKER';
    linkedWorkerId: string;
  }
): Promise<string> {
  const email = clampStr(input.email, 200).toLowerCase();
  if (!email || !email.includes('@')) throw new Error('Valid Google email is required.');
  const displayName = clampStr(input.displayName || email, 100) || 'Team Member';
  if (input.role === 'WORKER' && !input.linkedWorkerId) {
    throw new Error('Select a worker profile to link for Worker View-Only access.');
  }

  const id = crypto.randomUUID();
  const path = `workshopInvites/${id}`;
  try {
    await setDoc(doc(db, 'workshopInvites', id), {
      id,
      workshopId: workshop.id,
      workshopName: clampStr(workshop.name, 100),
      ownerUid,
      email,
      displayName,
      role: input.role,
      linkedWorkerId: input.role === 'WORKER' ? input.linkedWorkerId : '',
      active: true,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
    return id;
  } catch (err) {
    handleFirestoreError(err, OperationType.CREATE, path);
  }
}

export async function revokeInvite(inviteId: string): Promise<void> {
  const path = `workshopInvites/${inviteId}`;
  try {
    await deleteDoc(doc(db, 'workshopInvites', inviteId));
  } catch (err) {
    handleFirestoreError(err, OperationType.DELETE, path);
  }
}

export async function toggleMemberActive(
  workshopId: string,
  member: WorkshopMember,
  active: boolean
): Promise<void> {
  const path = `workshops/${workshopId}/members/${member.uid}`;
  try {
    await updateDoc(doc(db, 'workshops', workshopId, 'members', member.uid), {
      active,
      updatedAt: serverTimestamp(),
    });
  } catch (err) {
    handleFirestoreError(err, OperationType.UPDATE, path);
  }
}

export async function updateWorkshopLastBackup(
  workshopId: string,
  lastBackupIso: string
): Promise<void> {
  const path = `workshops/${workshopId}`;
  try {
    await updateDoc(doc(db, 'workshops', workshopId), {
      lastBackupIso: clampStr(lastBackupIso, 40),
      updatedAt: serverTimestamp(),
    });
  } catch (err) {
    handleFirestoreError(err, OperationType.UPDATE, path);
  }
}

async function commitBatchedOps(
  ops: Array<(batch: ReturnType<typeof writeBatch>) => void>,
  path: string,
  opType: OperationType
): Promise<void> {
  const CHUNK_SIZE = 350;
  for (let i = 0; i < ops.length; i += CHUNK_SIZE) {
    const chunk = ops.slice(i, i + CHUNK_SIZE);
    const batch = writeBatch(db);
    for (const apply of chunk) {
      apply(batch);
    }
    try {
      await batch.commit();
    } catch (err) {
      handleFirestoreError(err, opType, path);
    }
  }
}

export async function restoreWorkshopSnapshot(
  workshopId: string,
  user: User,
  member: WorkshopMember,
  snapshot: BackupSnapshot
): Promise<{ workers: number; rates: number; production: number; payments: number }> {
  // 1. Delete existing production, payments, workers, garmentRates
  const [prodSnap, paySnap, workersSnap, ratesSnap] = await Promise.all([
    getDocs(collection(db, 'workshops', workshopId, 'production')),
    getDocs(collection(db, 'workshops', workshopId, 'payments')),
    getDocs(collection(db, 'workshops', workshopId, 'workers')),
    getDocs(collection(db, 'workshops', workshopId, 'garmentRates')),
  ]);

  const deleteOps: Array<(b: ReturnType<typeof writeBatch>) => void> = [];
  prodSnap.forEach((d) => deleteOps.push((b) => b.delete(d.ref)));
  paySnap.forEach((d) => deleteOps.push((b) => b.delete(d.ref)));
  workersSnap.forEach((d) => deleteOps.push((b) => b.delete(d.ref)));
  ratesSnap.forEach((d) => deleteOps.push((b) => b.delete(d.ref)));
  await commitBatchedOps(deleteOps, `workshops/${workshopId}`, OperationType.DELETE);

  // 2. Update workshop metadata
  try {
    await updateDoc(doc(db, 'workshops', workshopId), {
      name: clampStr(snapshot.workshop.name, 100) || 'Restored Workshop',
      currencySymbol: clampStr(snapshot.workshop.currencySymbol, 8) || '₹',
      inviteCode: sanitizeInviteCode(snapshot.workshop.inviteCode),
      lastBackupIso: clampStr(snapshot.exportedAtIso || new Date().toISOString(), 40),
      updatedAt: serverTimestamp(),
    });
  } catch (err) {
    handleFirestoreError(err, OperationType.UPDATE, `workshops/${workshopId}`);
  }

  // 3. Write workers and garmentRates BEFORE production and payments (rules check exists())
  const validWorkerIds = new Set<string>();
  const validRateIds = new Set<string>();
  const parentWriteOps: Array<(b: ReturnType<typeof writeBatch>) => void> = [];

  for (const w of snapshot.workers ?? []) {
    const id = w.id || crypto.randomUUID();
    validWorkerIds.add(id);
    const ref = doc(db, 'workshops', workshopId, 'workers', id);
    parentWriteOps.push((b) =>
      b.set(ref, {
        id,
        workshopId,
        name: clampStr(w.name, 100) || 'Worker',
        phone: clampStr(w.phone, 24),
        skillCategory: clampStr(w.skillCategory, 60) || 'Tailor',
        email: clampStr(w.email, 200).toLowerCase(),
        active: Boolean(w.active),
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );
  }

  for (const r of snapshot.garmentRates ?? []) {
    const id = r.id || crypto.randomUUID();
    validRateIds.add(id);
    const ref = doc(db, 'workshops', workshopId, 'garmentRates', id);
    parentWriteOps.push((b) =>
      b.set(ref, {
        id,
        workshopId,
        garmentName: clampStr(r.garmentName, 100) || 'Garment',
        operationLabel: clampStr(r.operationLabel, 80) || 'Full Stitch',
        ratePerPiece: Math.max(0, Number(r.ratePerPiece) || 0),
        active: Boolean(r.active),
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );
  }

  await commitBatchedOps(parentWriteOps, `workshops/${workshopId}/workers`, OperationType.CREATE);

  // 4. Write production and payments referencing valid workers & rates
  const actorName = clampStr(member.displayName || user.displayName || user.email, 100) || 'Owner';
  const childWriteOps: Array<(b: ReturnType<typeof writeBatch>) => void> = [];
  let restoredProd = 0;
  let restoredPay = 0;

  for (const p of snapshot.productionEntries ?? []) {
    if (!validWorkerIds.has(p.workerId) || !validRateIds.has(p.garmentRateId)) continue;
    const id = p.id || crypto.randomUUID();
    const pieces = Math.max(1, Math.min(100000, Math.floor(Number(p.piecesCount) || 1)));
    const unitRate = Math.max(0, Number(p.unitRate) || 0);
    const totalAmount = Math.round(pieces * unitRate * 100) / 100;
    const workDate = /^\d{4}-\d{2}-\d{2}$/.test(p.workDate)
      ? p.workDate
      : new Date().toISOString().slice(0, 10);
    const ref = doc(db, 'workshops', workshopId, 'production', id);
    restoredProd++;
    childWriteOps.push((b) =>
      b.set(ref, {
        id,
        workshopId,
        workerId: p.workerId,
        workerName: clampStr(p.workerName, 100) || 'Worker',
        garmentRateId: p.garmentRateId,
        garmentName: clampStr(p.garmentName, 100) || 'Garment',
        piecesCount: pieces,
        unitRate,
        totalAmount,
        batchNote: clampStr(p.batchNote, 200),
        workDate,
        loggedByUid: user.uid,
        loggedByName: clampStr(p.loggedByName, 100) || actorName,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );
  }

  for (const pay of snapshot.paymentTransactions ?? []) {
    if (!validWorkerIds.has(pay.workerId)) continue;
    const amount = Number(pay.amount) || 0;
    if (amount <= 0) continue;
    const id = pay.id || crypto.randomUUID();
    const txDate = /^\d{4}-\d{2}-\d{2}$/.test(pay.transactionDate)
      ? pay.transactionDate
      : new Date().toISOString().slice(0, 10);
    const ref = doc(db, 'workshops', workshopId, 'payments', id);
    restoredPay++;
    childWriteOps.push((b) =>
      b.set(ref, {
        id,
        workshopId,
        workerId: pay.workerId,
        workerName: clampStr(pay.workerName, 100) || 'Worker',
        type:
          pay.type === 'ADVANCE' || pay.type === 'DEDUCTION' || pay.type === 'PAYOUT'
            ? pay.type
            : 'PAYOUT',
        amount,
        paymentMethod:
          pay.paymentMethod === 'CASH' ||
          pay.paymentMethod === 'UPI' ||
          pay.paymentMethod === 'BANK'
            ? pay.paymentMethod
            : 'CASH',
        note: clampStr(pay.note, 200),
        transactionDate: txDate,
        recordedByUid: user.uid,
        recordedByName: clampStr(pay.recordedByName, 100) || actorName,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );
  }

  await commitBatchedOps(childWriteOps, `workshops/${workshopId}/production`, OperationType.CREATE);

  return {
    workers: validWorkerIds.size,
    rates: validRateIds.size,
    production: restoredProd,
    payments: restoredPay,
  };
}
