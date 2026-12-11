export type UserRole = 'OWNER' | 'SUPERVISOR' | 'WORKER';
export type PaymentType = 'ADVANCE' | 'DEDUCTION' | 'PAYOUT';
export type PaymentMethod = 'CASH' | 'UPI' | 'BANK';

export interface Workshop {
  id: string;
  name: string;
  currencySymbol: string;
  ownerUid: string;
  ownerEmail: string;
  inviteCode: string;
  lastBackupIso: string;
}

export interface WorkshopMember {
  uid: string;
  workshopId: string;
  email: string;
  displayName: string;
  role: UserRole;
  linkedWorkerId: string;
  inviteId: string;
  active: boolean;
}

export interface WorkshopInvite {
  id: string;
  workshopId: string;
  workshopName: string;
  ownerUid: string;
  email: string;
  displayName: string;
  role: 'SUPERVISOR' | 'WORKER';
  linkedWorkerId: string;
  active: boolean;
}

export interface WorkerProfile {
  id: string;
  workshopId: string;
  name: string;
  phone: string;
  skillCategory: string;
  email: string;
  active: boolean;
}

export interface GarmentRate {
  id: string;
  workshopId: string;
  garmentName: string;
  operationLabel: string;
  ratePerPiece: number;
  active: boolean;
}

export interface ProductionEntry {
  id: string;
  workshopId: string;
  workerId: string;
  workerName: string;
  garmentRateId: string;
  garmentName: string;
  piecesCount: number;
  unitRate: number;
  totalAmount: number;
  batchNote: string;
  workDate: string;
  loggedByUid: string;
  loggedByName: string;
  createdAtMillis: number;
}

export interface PaymentTransaction {
  id: string;
  workshopId: string;
  workerId: string;
  workerName: string;
  type: PaymentType;
  amount: number;
  paymentMethod: PaymentMethod;
  note: string;
  transactionDate: string;
  recordedByUid: string;
  recordedByName: string;
  createdAtMillis: number;
}

export interface WorkerLedgerSummary {
  worker: WorkerProfile;
  totalPieces: number;
  totalEarned: number;
  totalAdvances: number;
  totalDeductions: number;
  totalPaid: number;
  netPayable: number;
}

export interface DriveBackupFile {
  id: string;
  name: string;
  modifiedTime: string;
  size: string;
}

export interface BackupSnapshot {
  schemaVersion: number;
  exportedAtIso: string;
  workshop: Workshop;
  workers: WorkerProfile[];
  garmentRates: GarmentRate[];
  productionEntries: ProductionEntry[];
  paymentTransactions: PaymentTransaction[];
  invites: WorkshopInvite[];
}

export function formatCurrency(amount: number, symbol: string): string {
  const abs = Math.abs(amount);
  const formatted = new Intl.NumberFormat('en-US', {
    minimumFractionDigits: abs % 1 === 0 ? 0 : 2,
    maximumFractionDigits: 2,
  }).format(abs);
  return amount < 0 ? `-${symbol}${formatted}` : `${symbol}${formatted}`;
}

export function todayIsoDate(): string {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, '0');
  const d = String(now.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export function yesterdayIsoDate(): string {
  const d = new Date();
  d.setDate(d.getDate() - 1);
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

export function roleLabel(role: UserRole): string {
  if (role === 'OWNER') return 'Owner';
  if (role === 'SUPERVISOR') return 'Supervisor';
  return 'Worker (View-Only)';
}
