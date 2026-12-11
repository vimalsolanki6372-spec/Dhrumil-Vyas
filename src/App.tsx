import React, { useEffect, useMemo, useRef, useState } from 'react';
import { User } from 'firebase/auth';
import {
  ArrowLeft,
  CheckCircle2,
  ClipboardList,
  Cloud,
  CloudDownload,
  CloudUpload,
  CreditCard,
  Download,
  Edit3,
  FileJson,
  HardDrive,
  LogOut,
  Moon,
  Plus,
  RefreshCw,
  Scissors,
  Search,
  ShieldCheck,
  Sun,
  Trash2,
  UserPlus,
  Users,
  Wallet,
} from 'lucide-react';
import {
  ConfirmDialog,
  OfflineIndicator,
  PWAInstallButton,
} from './components/PWAComponents';
import {
  GarmentRateModal,
  InviteMemberModal,
  LogProductionModal,
  RecordPaymentModal,
  WorkerModal,
} from './components/WorkshopModals';
import {
  downloadDriveBackup,
  listDriveBackups,
  uploadDriveBackup,
} from './driveBackup';
import {
  googleSignIn,
  initAuth,
  logout,
  testConnection,
} from './firebase';
import {
  BackupSnapshot,
  DriveBackupFile,
  formatCurrency,
  GarmentRate,
  PaymentMethod,
  PaymentTransaction,
  PaymentType,
  ProductionEntry,
  roleLabel,
  todayIsoDate,
  WorkerLedgerSummary,
  WorkerProfile,
  Workshop,
  WorkshopInvite,
  WorkshopMember,
  yesterdayIsoDate,
} from './types';
import {
  acceptInvite,
  createOrUpdateInvite,
  createWorkshop,
  deletePaymentTransaction,
  deleteProductionEntry,
  logProductionEntry,
  recordPaymentTransaction,
  resolveUserSession,
  restoreWorkshopSnapshot,
  revokeInvite,
  saveGarmentRate,
  saveWorker,
  subscribeGarmentRates,
  subscribeInvites,
  subscribeMembers,
  subscribePayments,
  subscribeProduction,
  subscribeWorkers,
  subscribeWorkshop,
  toggleMemberActive,
  updateProductionEntry,
  updateWorkshopLastBackup,
} from './workshopService';

type NavTab = 'TODAY' | 'WORKERS' | 'PAYMENTS' | 'BACKUP' | 'MY_WORK' | 'EARNINGS' | 'ACCOUNT';

interface PendingConfirm {
  title: string;
  message: string;
  confirmLabel: string;
  destructive?: boolean;
  action: () => Promise<void>;
}

export default function App() {
  const [darkMode, setDarkMode] = useState<boolean>(() => {
    if (typeof window === 'undefined') return false;
    return localStorage.getItem('stitchledger_theme') === 'dark';
  });

  const [authReady, setAuthReady] = useState(false);
  const [user, setUser] = useState<User | null>(null);
  const [driveToken, setDriveToken] = useState<string | null>(null);

  const [sessionLoading, setSessionLoading] = useState(false);
  const [sessionState, setSessionState] = useState<'NONE' | 'ONBOARDING' | 'READY'>('NONE');
  const [pendingInvites, setPendingInvites] = useState<WorkshopInvite[]>([]);
  const [workshop, setWorkshop] = useState<Workshop | null>(null);
  const [member, setMember] = useState<WorkshopMember | null>(null);

  // Live workshop data
  const [workers, setWorkers] = useState<WorkerProfile[]>([]);
  const [rates, setRates] = useState<GarmentRate[]>([]);
  const [production, setProduction] = useState<ProductionEntry[]>([]);
  const [payments, setPayments] = useState<PaymentTransaction[]>([]);
  const [members, setMembers] = useState<WorkshopMember[]>([]);
  const [invites, setInvites] = useState<WorkshopInvite[]>([]);

  // Navigation & filters
  const [activeTab, setActiveTab] = useState<NavTab>('TODAY');
  const [selectedDate, setSelectedDate] = useState<string>(todayIsoDate());
  const [todaySearch, setTodaySearch] = useState('');
  const [workersSubTab, setWorkersSubTab] = useState<'WORKERS' | 'RATES'>('WORKERS');
  const [workerSearch, setWorkerSearch] = useState('');
  const [selectedWorkerId, setSelectedWorkerId] = useState<string | null>(null);
  const [paymentFilter, setPaymentFilter] = useState<'ALL' | PaymentType>('ALL');

  // Onboarding form
  const [newWorkshopName, setNewWorkshopName] = useState('');
  const [newCurrency, setNewCurrency] = useState('₹');
  const [authBusy, setAuthBusy] = useState(false);

  // Modals
  const [productionModalOpen, setProductionModalOpen] = useState(false);
  const [editingProduction, setEditingProduction] = useState<ProductionEntry | null>(null);
  const [modalInitialWorkerId, setModalInitialWorkerId] = useState<string | undefined>(undefined);

  const [workerModalOpen, setWorkerModalOpen] = useState(false);
  const [editingWorker, setEditingWorker] = useState<WorkerProfile | null>(null);

  const [rateModalOpen, setRateModalOpen] = useState(false);
  const [editingRate, setEditingRate] = useState<GarmentRate | null>(null);

  const [paymentModalOpen, setPaymentModalOpen] = useState(false);
  const [paymentModalType, setPaymentModalType] = useState<PaymentType>('PAYOUT');

  const [inviteModalOpen, setInviteModalOpen] = useState(false);
  const [accountModalOpen, setAccountModalOpen] = useState(false);

  // Drive backup state
  const [driveBackups, setDriveBackups] = useState<DriveBackupFile[]>([]);
  const [driveBusy, setDriveBusy] = useState(false);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  // Feedback & confirmation
  const [toast, setToast] = useState<{ kind: 'ok' | 'err'; text: string } | null>(null);
  const [confirmState, setConfirmState] = useState<PendingConfirm | null>(null);

  useEffect(() => {
    document.documentElement.classList.toggle('dark', darkMode);
    localStorage.setItem('stitchledger_theme', darkMode ? 'dark' : 'light');
  }, [darkMode]);

  useEffect(() => {
    void testConnection();
    const unsub = initAuth((u, token) => {
      setUser(u);
      setDriveToken(token);
      setAuthReady(true);
    });
    return unsub;
  }, []);

  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(null), 4500);
    return () => clearTimeout(t);
  }, [toast]);

  const showError = (err: unknown, fallback = 'Operation failed.') => {
    const raw = err instanceof Error ? err.message : fallback;
    try {
      const parsed = JSON.parse(raw) as { error?: string };
      setToast({ kind: 'err', text: parsed.error || fallback });
    } catch {
      setToast({ kind: 'err', text: raw || fallback });
    }
  };

  // Resolve user's workshop and role after auth changes
  useEffect(() => {
    if (!user) {
      setSessionState('NONE');
      setWorkshop(null);
      setMember(null);
      setPendingInvites([]);
      return;
    }

    let cancelled = false;
    setSessionLoading(true);
    resolveUserSession(user)
      .then((res) => {
        if (cancelled) return;
        if (res.status === 'READY' && res.workshop && res.member) {
          setWorkshop(res.workshop);
          setMember(res.member);
          setSessionState('READY');
          setActiveTab(res.member.role === 'WORKER' ? 'MY_WORK' : 'TODAY');
        } else {
          setPendingInvites(res.invites);
          setSessionState('ONBOARDING');
        }
      })
      .catch((err) => {
        if (!cancelled) {
          showError(err, 'Could not load workshop session.');
          setSessionState('ONBOARDING');
        }
      })
      .finally(() => {
        if (!cancelled) setSessionLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, [user]);

  // Real-time Firestore subscriptions bound to active workshop & role
  useEffect(() => {
    if (sessionState !== 'READY' || !workshop?.id || !member) return;

    const unsubs = [
      subscribeWorkshop(workshop.id, (ws) => {
        if (ws) setWorkshop(ws);
      }),
      subscribeWorkers(workshop.id, member.role, member.linkedWorkerId, setWorkers),
      subscribeGarmentRates(workshop.id, setRates),
      subscribeProduction(workshop.id, member.role, member.linkedWorkerId, setProduction),
      subscribePayments(workshop.id, member.role, member.linkedWorkerId, setPayments),
    ];

    if (member.role === 'OWNER') {
      unsubs.push(subscribeMembers(workshop.id, setMembers));
      unsubs.push(subscribeInvites(workshop.id, workshop.ownerUid, setInvites));
    } else {
      setMembers([]);
      setInvites([]);
    }

    return () => {
      for (const u of unsubs) u();
    };
  }, [sessionState, workshop?.id, member?.role, member?.linkedWorkerId]);

  // Derived worker ledger summaries: Earned - Advances - Deductions - Paid
  const workerSummaries = useMemo<WorkerLedgerSummary[]>(() => {
    return workers.map((worker) => {
      const wProd = production.filter((p) => p.workerId === worker.id);
      const wPay = payments.filter((p) => p.workerId === worker.id);

      const totalPieces = wProd.reduce((sum, p) => sum + p.piecesCount, 0);
      const totalEarned = wProd.reduce((sum, p) => sum + p.totalAmount, 0);
      const totalAdvances = wPay
        .filter((p) => p.type === 'ADVANCE')
        .reduce((sum, p) => sum + p.amount, 0);
      const totalDeductions = wPay
        .filter((p) => p.type === 'DEDUCTION')
        .reduce((sum, p) => sum + p.amount, 0);
      const totalPaid = wPay
        .filter((p) => p.type === 'PAYOUT')
        .reduce((sum, p) => sum + p.amount, 0);

      const netPayable =
        Math.round((totalEarned - totalAdvances - totalDeductions - totalPaid) * 100) / 100;

      return {
        worker,
        totalPieces,
        totalEarned,
        totalAdvances,
        totalDeductions,
        totalPaid,
        netPayable,
      };
    });
  }, [workers, production, payments]);

  const balancesByWorkerId = useMemo<Record<string, number>>(() => {
    const map: Record<string, number> = {};
    for (const s of workerSummaries) {
      map[s.worker.id] = s.netPayable;
    }
    return map;
  }, [workerSummaries]);

  const currency = workshop?.currencySymbol || '₹';

  const dateProduction = useMemo(() => {
    const q = todaySearch.trim().toLowerCase();
    return production.filter((p) => {
      if (p.workDate !== selectedDate) return false;
      if (!q) return true;
      return (
        p.workerName.toLowerCase().includes(q) ||
        p.garmentName.toLowerCase().includes(q) ||
        p.batchNote.toLowerCase().includes(q)
      );
    });
  }, [production, selectedDate, todaySearch]);

  const dateStats = useMemo(() => {
    const pieces = dateProduction.reduce((s, p) => s + p.piecesCount, 0);
    const earned = dateProduction.reduce((s, p) => s + p.totalAmount, 0);
    const activeWorkerSet = new Set(dateProduction.map((p) => p.workerId));
    return { pieces, earned, workerCount: activeWorkerSet.size };
  }, [dateProduction]);

  const totalOutstanding = useMemo(() => {
    return workerSummaries.reduce((sum, s) => sum + Math.max(0, s.netPayable), 0);
  }, [workerSummaries]);

  const handleGoogleSignIn = async () => {
    setAuthBusy(true);
    try {
      const res = await googleSignIn();
      setUser(res.user);
      setDriveToken(res.accessToken);
    } catch (err) {
      showError(err, 'Google Sign-In failed.');
    } finally {
      setAuthBusy(false);
    }
  };

  const handleCreateWorkshop = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!user) return;
    setAuthBusy(true);
    try {
      const created = await createWorkshop(user, newWorkshopName, newCurrency);
      setWorkshop(created.workshop);
      setMember(created.member);
      setSessionState('READY');
      setActiveTab('TODAY');
      setToast({ kind: 'ok', text: `Workshop "${created.workshop.name}" is ready.` });
    } catch (err) {
      showError(err, 'Could not create workshop.');
    } finally {
      setAuthBusy(false);
    }
  };

  const handleAcceptInvite = async (invite: WorkshopInvite) => {
    if (!user) return;
    setAuthBusy(true);
    try {
      const joined = await acceptInvite(user, invite);
      setWorkshop(joined.workshop);
      setMember(joined.member);
      setSessionState('READY');
      setActiveTab(joined.member.role === 'WORKER' ? 'MY_WORK' : 'TODAY');
      setToast({ kind: 'ok', text: `Joined ${joined.workshop.name}.` });
    } catch (err) {
      showError(err, 'Could not join workshop.');
    } finally {
      setAuthBusy(false);
    }
  };

  const buildSnapshot = (): BackupSnapshot => {
    if (!workshop) throw new Error('No active workshop.');
    return {
      schemaVersion: 1,
      exportedAtIso: new Date().toISOString(),
      workshop,
      workers,
      garmentRates: rates,
      productionEntries: production,
      paymentTransactions: payments,
      invites,
    };
  };

  const handleRefreshDriveBackups = async () => {
    if (!driveToken) {
      setToast({ kind: 'err', text: 'Connect Google Drive first to list backups.' });
      return;
    }
    setDriveBusy(true);
    try {
      const files = await listDriveBackups(driveToken);
      setDriveBackups(files);
    } catch (err) {
      showError(err, 'Failed to load Drive backups.');
    } finally {
      setDriveBusy(false);
    }
  };

  const executeDriveUpload = async () => {
    if (!driveToken || !workshop) return;
    setDriveBusy(true);
    try {
      const snapshot = buildSnapshot();
      const stamp = new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19);
      const safeName = workshop.name.replace(/[^a-zA-Z0-9_-]/g, '_').slice(0, 32) || 'workshop';
      const fileName = `stitchledger-${safeName}-${stamp}.json`;
      await uploadDriveBackup(driveToken, fileName, snapshot);
      await updateWorkshopLastBackup(workshop.id, snapshot.exportedAtIso);
      const files = await listDriveBackups(driveToken);
      setDriveBackups(files);
      setToast({ kind: 'ok', text: 'Workshop backup saved to Google Drive.' });
    } catch (err) {
      showError(err, 'Google Drive backup failed.');
    } finally {
      setDriveBusy(false);
    }
  };

  const executeDriveRestore = async (file: DriveBackupFile) => {
    if (!driveToken || !workshop || !user || !member) return;
    setDriveBusy(true);
    try {
      const snapshot = await downloadDriveBackup(driveToken, file.id);
      const counts = await restoreWorkshopSnapshot(workshop.id, user, member, snapshot);
      setToast({
        kind: 'ok',
        text: `Restored ${counts.workers} workers, ${counts.rates} rates, ${counts.production} batches, and ${counts.payments} payments.`,
      });
    } catch (err) {
      showError(err, 'Restore from Google Drive failed.');
    } finally {
      setDriveBusy(false);
    }
  };

  const handleDownloadLocalJson = () => {
    try {
      const snapshot = buildSnapshot();
      const blob = new Blob([JSON.stringify(snapshot, null, 2)], {
        type: 'application/json',
      });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `stitchledger-backup-${todayIsoDate()}.json`;
      a.click();
      URL.revokeObjectURL(url);
      setToast({ kind: 'ok', text: 'Local JSON backup downloaded.' });
    } catch (err) {
      showError(err);
    }
  };

  const handleLocalFileSelected = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file || !workshop || !user || !member) return;
    try {
      const text = await file.text();
      const snapshot = JSON.parse(text) as BackupSnapshot;
      if (!snapshot?.workshop?.id || !Array.isArray(snapshot.workers)) {
        throw new Error('Selected file is not a valid StitchLedger backup.');
      }
      setConfirmState({
        title: 'Restore from Local JSON?',
        message: `This will replace current workers, rates, production entries, and payments in "${workshop.name}" with "${file.name}".`,
        confirmLabel: 'Restore Snapshot',
        destructive: true,
        action: async () => {
          const counts = await restoreWorkshopSnapshot(workshop.id, user, member, snapshot);
          setToast({
            kind: 'ok',
            text: `Restored ${counts.workers} workers and ${counts.production} production batches.`,
          });
        },
      });
    } catch (err) {
      showError(err, 'Invalid JSON backup file.');
    }
  };

  // Sign-In Screen
  if (!authReady || sessionLoading) {
    return (
      <div className="min-h-screen flex flex-col items-center justify-center bg-[#F8F7F4] dark:bg-[#0F172A] px-4">
        <div className="flex items-center gap-3 text-slate-700 dark:text-slate-200">
          <Scissors className="w-6 h-6 text-[#1E3A8A] dark:text-blue-400 animate-spin" />
          <span className="text-sm font-medium">Loading StitchLedger...</span>
        </div>
      </div>
    );
  }

  if (!user) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-[#F8F7F4] dark:bg-[#0F172A] p-4">
        <div className="w-full max-w-md rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-7 shadow-sm">
          <div className="flex items-center gap-3">
            <div className="w-11 h-11 rounded-xl bg-[#1E3A8A] text-white flex items-center justify-center">
              <Scissors className="w-6 h-6" />
            </div>
            <div>
              <h1 className="text-xl font-bold text-slate-900 dark:text-white tracking-tight">
                StitchLedger
              </h1>
              <p className="text-xs text-slate-500 dark:text-slate-400">
                Workshop Production &amp; Worker Payout Ledger
              </p>
            </div>
          </div>

          <div className="mt-6 space-y-2.5 text-sm text-slate-600 dark:text-slate-300">
            <p className="flex items-center gap-2">
              <CheckCircle2 className="w-4 h-4 text-[#15803D] dark:text-emerald-400 shrink-0" />
              Log daily piece-rate stitching batches in seconds
            </p>
            <p className="flex items-center gap-2">
              <CheckCircle2 className="w-4 h-4 text-[#15803D] dark:text-emerald-400 shrink-0" />
              Track worker advances, deductions &amp; net payable
            </p>
            <p className="flex items-center gap-2">
              <CheckCircle2 className="w-4 h-4 text-[#15803D] dark:text-emerald-400 shrink-0" />
              Multi-user roles &amp; manual Google Drive backup
            </p>
          </div>

          <button
            onClick={handleGoogleSignIn}
            disabled={authBusy}
            className="mt-7 w-full min-h-[48px] rounded-xl border border-slate-300 dark:border-slate-600 bg-white dark:bg-slate-800 hover:bg-slate-50 dark:hover:bg-slate-700/70 flex items-center justify-center gap-3 text-sm font-semibold text-slate-800 dark:text-slate-100 transition disabled:opacity-50"
          >
            <svg className="w-5 h-5" viewBox="0 0 24 24" aria-hidden="true">
              <path
                fill="#4285F4"
                d="M23.745 12.27c0-.7-.06-1.4-.19-2.07H12v4.51h6.6c-.29 1.52-1.14 2.82-2.4 3.68v3.05h3.88c2.27-2.09 3.665-5.17 3.665-9.17Z"
              />
              <path
                fill="#34A853"
                d="M12 24c3.24 0 5.95-1.08 7.93-2.91l-3.88-3.05c-1.08.72-2.45 1.16-4.05 1.16-3.12 0-5.77-2.11-6.72-4.96H1.29v3.14C3.26 21.3 7.31 24 12 24Z"
              />
              <path
                fill="#FBBC05"
                d="M5.28 14.24c-.24-.72-.38-1.49-.38-2.24s.14-1.52.38-2.24V6.62H1.29C.47 8.24 0 10.06 0 12s.47 3.76 1.29 5.38l3.99-3.14Z"
              />
              <path
                fill="#EA4335"
                d="M12 4.75c1.77 0 3.35.61 4.6 1.8l3.42-3.42C17.95 1.19 15.24 0 12 0 7.31 0 3.26 2.7 1.29 6.62l3.99 3.14c.95-2.85 3.6-4.96 6.72-4.96Z"
              />
            </svg>
            {authBusy ? 'Signing in...' : 'Sign in with Google'}
          </button>

          {toast && (
            <p className="mt-4 text-xs text-center text-[#B91C1C] dark:text-red-400">
              {toast.text}
            </p>
          )}
        </div>
      </div>
    );
  }

  // Onboarding Screen (Pending Invites or Create Workshop)
  if (sessionState === 'ONBOARDING' || !workshop || !member) {
    return (
      <div className="min-h-screen bg-[#F8F7F4] dark:bg-[#0F172A] p-4 flex items-center justify-center">
        <div className="w-full max-w-lg space-y-5">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2.5">
              <div className="w-9 h-9 rounded-xl bg-[#1E3A8A] text-white flex items-center justify-center">
                <Scissors className="w-5 h-5" />
              </div>
              <div>
                <h1 className="text-lg font-bold text-slate-900 dark:text-white">StitchLedger</h1>
                <p className="text-xs text-slate-500 dark:text-slate-400">{user.email}</p>
              </div>
            </div>
            <button
              onClick={() => logout()}
              className="min-h-[44px] px-3 rounded-xl border border-slate-300 dark:border-slate-700 text-xs font-medium text-slate-700 dark:text-slate-200 flex items-center gap-1.5"
            >
              <LogOut className="w-3.5 h-3.5" />
              Sign out
            </button>
          </div>

          {pendingInvites.length > 0 && (
            <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-5 space-y-3">
              <h2 className="text-base font-semibold text-slate-900 dark:text-white">
                Pending Workshop Invitations
              </h2>
              {pendingInvites.map((inv) => (
                <div
                  key={inv.id}
                  className="flex items-center justify-between gap-3 pt-3 border-t border-slate-100 dark:border-slate-800"
                >
                  <div className="min-w-0">
                    <p className="text-sm font-semibold text-slate-900 dark:text-white truncate">
                      {inv.workshopName}
                    </p>
                    <p className="text-xs text-slate-500 dark:text-slate-400">
                      {roleLabel(inv.role)} · {inv.displayName}
                    </p>
                  </div>
                  <button
                    onClick={() => handleAcceptInvite(inv)}
                    disabled={authBusy}
                    className="min-h-[44px] px-4 rounded-xl bg-[#1E3A8A] text-white text-xs font-semibold whitespace-nowrap shrink-0"
                  >
                    Join Workshop
                  </button>
                </div>
              ))}
            </div>
          )}

          <form
            onSubmit={handleCreateWorkshop}
            className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-6 space-y-4"
          >
            <div>
              <h2 className="text-base font-semibold text-slate-900 dark:text-white">
                Set Up Your Stitching Workshop
              </h2>
              <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
                Create an owner ledger for your job workers, garment piece rates, and payouts.
              </p>
            </div>

            <div>
              <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
                Workshop Name
              </label>
              <input
                type="text"
                required
                maxLength={100}
                placeholder="e.g. Solanki Garments Unit 1"
                value={newWorkshopName}
                onChange={(e) => setNewWorkshopName(e.target.value)}
                className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm"
              />
            </div>

            <div>
              <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
                Currency Symbol
              </label>
              <select
                value={newCurrency}
                onChange={(e) => setNewCurrency(e.target.value)}
                className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm"
              >
                <option value="₹">₹ (INR)</option>
                <option value="$">$ (USD)</option>
                <option value="€">€ (EUR)</option>
                <option value="£">£ (GBP)</option>
                <option value="AED">AED</option>
              </select>
            </div>

            <button
              type="submit"
              disabled={authBusy}
              className="w-full min-h-[48px] rounded-xl bg-[#1E3A8A] dark:bg-blue-600 text-white text-sm font-semibold disabled:opacity-50"
            >
              {authBusy ? 'Creating Workshop...' : 'Create Workshop as Owner'}
            </button>

            {toast && (
              <p className="text-xs text-[#B91C1C] dark:text-red-400">{toast.text}</p>
            )}
          </form>
        </div>
      </div>
    );
  }

  const isOwner = member.role === 'OWNER';
  const isSupervisor = member.role === 'SUPERVISOR';
  const isWorker = member.role === 'WORKER';

  const navItems: { id: NavTab; label: string; icon: React.ReactNode }[] = isWorker
    ? [
        { id: 'MY_WORK', label: 'My Work', icon: <ClipboardList className="w-5 h-5" /> },
        { id: 'EARNINGS', label: 'Earnings', icon: <Wallet className="w-5 h-5" /> },
        { id: 'ACCOUNT', label: 'Account', icon: <ShieldCheck className="w-5 h-5" /> },
      ]
    : isSupervisor
    ? [
        { id: 'TODAY', label: 'Today', icon: <ClipboardList className="w-5 h-5" /> },
        { id: 'WORKERS', label: 'Workers', icon: <Users className="w-5 h-5" /> },
      ]
    : [
        { id: 'TODAY', label: 'Today', icon: <ClipboardList className="w-5 h-5" /> },
        { id: 'WORKERS', label: 'Workers', icon: <Users className="w-5 h-5" /> },
        { id: 'PAYMENTS', label: 'Payments', icon: <CreditCard className="w-5 h-5" /> },
        { id: 'BACKUP', label: 'Backup', icon: <HardDrive className="w-5 h-5" /> },
      ];

  const selectedWorkerSummary = selectedWorkerId
    ? workerSummaries.find((s) => s.worker.id === selectedWorkerId) ?? null
    : null;

  const myWorkerSummary = workerSummaries[0] ?? null;

  return (
    <div className="min-h-screen bg-[#F8F7F4] dark:bg-[#0F172A] text-[#0F172A] dark:text-[#F8FAFC] flex flex-col">
      <OfflineIndicator />

      {/* Top App Bar */}
      <header className="sticky top-0 z-30 h-13 bg-white/95 dark:bg-[#1E293B]/95 backdrop-blur-xs border-b border-slate-200 dark:border-slate-800 px-4 flex items-center justify-between gap-4">
        <div className="flex items-center gap-2.5 min-w-0">
          <div className="w-8 h-8 rounded-lg bg-[#1E3A8A] text-white flex items-center justify-center shrink-0">
            <Scissors className="w-4 h-4" />
          </div>
          <span className="text-sm font-bold text-slate-900 dark:text-white truncate whitespace-nowrap">
            {workshop.name}
          </span>
        </div>

        <div className="flex items-center gap-2 shrink-0">
          <PWAInstallButton />
          <button
            onClick={() => setDarkMode((d) => !d)}
            aria-label="Toggle color theme"
            className="min-h-[44px] min-w-[44px] rounded-xl flex items-center justify-center text-slate-600 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800"
          >
            {darkMode ? <Sun className="w-4 h-4" /> : <Moon className="w-4 h-4" />}
          </button>
          <button
            onClick={() => setAccountModalOpen(true)}
            className="min-h-[44px] px-3 rounded-xl border border-slate-200 dark:border-slate-700 text-xs font-medium text-slate-700 dark:text-slate-200 hover:bg-slate-100 dark:hover:bg-slate-800 whitespace-nowrap shrink-0"
          >
            Account
          </button>
        </div>
      </header>

      <div className="flex-1 flex max-w-6xl w-full mx-auto">
        {/* Desktop Sidebar */}
        <aside className="hidden lg:flex w-60 shrink-0 flex-col border-r border-slate-200 dark:border-slate-800 bg-white/60 dark:bg-[#1E293B]/40 p-4 gap-1.5">
          <div className="px-2 pb-3 mb-1 border-b border-slate-200/80 dark:border-slate-800">
            <p className="text-xs font-semibold text-slate-900 dark:text-white truncate">
              {member.displayName}
            </p>
            <p className="text-[11px] text-slate-500 dark:text-slate-400 truncate">
              {roleLabel(member.role)}
            </p>
          </div>
          {navItems.map((item) => {
            const active = activeTab === item.id;
            return (
              <button
                key={item.id}
                onClick={() => {
                  setActiveTab(item.id);
                  setSelectedWorkerId(null);
                }}
                className={`min-h-[44px] px-3.5 rounded-xl flex items-center gap-3 text-sm font-medium transition whitespace-nowrap ${
                  active
                    ? 'bg-[#1E3A8A] text-white dark:bg-blue-600'
                    : 'text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800'
                }`}
              >
                {item.icon}
                <span>{item.label}</span>
              </button>
            );
          })}
        </aside>

        {/* Main Scrollable Content */}
        <main className="flex-1 p-4 sm:p-6 pb-24 lg:pb-8 min-w-0">
          {toast && (
            <div
              className={`mb-4 rounded-xl border px-4 py-3 text-sm flex items-center justify-between gap-3 ${
                toast.kind === 'ok'
                  ? 'bg-emerald-50 dark:bg-emerald-950/60 border-emerald-200 dark:border-emerald-900 text-emerald-800 dark:text-emerald-200'
                  : 'bg-red-50 dark:bg-red-950/60 border-red-200 dark:border-red-900 text-red-700 dark:text-red-300'
              }`}
            >
              <span>{toast.text}</span>
              <button
                onClick={() => setToast(null)}
                className="text-xs font-semibold underline shrink-0"
              >
                Dismiss
              </button>
            </div>
          )}

          {/* TAB: TODAY PRODUCTION (OWNER / SUPERVISOR) */}
          {activeTab === 'TODAY' && !isWorker && (
            <div className="space-y-5">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div>
                  <h2 className="text-xl font-bold text-slate-900 dark:text-white">
                    Daily Production Log
                  </h2>
                  <p className="text-xs text-slate-500 dark:text-slate-400">
                    Record finished stitching batches by worker and garment piece rate.
                  </p>
                </div>
                <button
                  onClick={() => {
                    setEditingProduction(null);
                    setModalInitialWorkerId(undefined);
                    setProductionModalOpen(true);
                  }}
                  className="min-h-[44px] px-4 rounded-xl bg-[#1E3A8A] dark:bg-blue-600 text-white text-sm font-semibold inline-flex items-center gap-2 whitespace-nowrap shrink-0 hover:opacity-95"
                >
                  <Plus className="w-4 h-4" />
                  Log Stitching Batch
                </button>
              </div>

              {/* Date switcher + Search */}
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div className="flex items-center gap-2 flex-wrap">
                  <button
                    onClick={() => setSelectedDate(todayIsoDate())}
                    className={`min-h-[44px] px-3.5 rounded-xl border text-xs font-semibold whitespace-nowrap shrink-0 ${
                      selectedDate === todayIsoDate()
                        ? 'border-[#1E3A8A] bg-[#1E3A8A] text-white dark:border-blue-500 dark:bg-blue-600'
                        : 'border-slate-300 dark:border-slate-700 bg-white dark:bg-[#1E293B]'
                    }`}
                  >
                    Today
                  </button>
                  <button
                    onClick={() => setSelectedDate(yesterdayIsoDate())}
                    className={`min-h-[44px] px-3.5 rounded-xl border text-xs font-semibold whitespace-nowrap shrink-0 ${
                      selectedDate === yesterdayIsoDate()
                        ? 'border-[#1E3A8A] bg-[#1E3A8A] text-white dark:border-blue-500 dark:bg-blue-600'
                        : 'border-slate-300 dark:border-slate-700 bg-white dark:bg-[#1E293B]'
                    }`}
                  >
                    Yesterday
                  </button>
                  <input
                    type="date"
                    value={selectedDate}
                    onChange={(e) => setSelectedDate(e.target.value)}
                    className="min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-[#1E293B] px-3 text-xs font-tabular"
                  />
                </div>

                <div className="relative flex-1 min-w-[200px] max-w-xs">
                  <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
                  <input
                    type="text"
                    placeholder="Filter worker or garment..."
                    value={todaySearch}
                    onChange={(e) => setTodaySearch(e.target.value)}
                    className="w-full min-h-[44px] pl-9 pr-3 rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-[#1E293B] text-sm"
                  />
                </div>
              </div>

              {/* Compact Summary Strip */}
              <div className="grid grid-cols-3 gap-3">
                <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-4">
                  <p className="text-xs text-slate-500 dark:text-slate-400">Pieces</p>
                  <p className="mt-1 text-xl font-bold font-tabular">{dateStats.pieces}</p>
                </div>
                <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-4">
                  <p className="text-xs text-slate-500 dark:text-slate-400">Wages Earned</p>
                  <p className="mt-1 text-xl font-bold font-tabular text-[#15803D] dark:text-emerald-400">
                    {formatCurrency(dateStats.earned, currency)}
                  </p>
                </div>
                <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-4">
                  <p className="text-xs text-slate-500 dark:text-slate-400">Active Workers</p>
                  <p className="mt-1 text-xl font-bold font-tabular">{dateStats.workerCount}</p>
                </div>
              </div>

              {/* Production Entries List */}
              {workers.length === 0 || rates.length === 0 ? (
                <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-6 text-center space-y-3">
                  <p className="text-sm font-medium text-slate-800 dark:text-slate-200">
                    {workers.length === 0
                      ? 'Add your job workers and garment piece rates first to start logging daily stitching.'
                      : 'Add at least one garment piece rate to start logging stitching batches.'}
                  </p>
                  <button
                    onClick={() => {
                      setActiveTab('WORKERS');
                      setWorkersSubTab(workers.length === 0 ? 'WORKERS' : 'RATES');
                    }}
                    className="min-h-[44px] px-4 rounded-xl bg-[#1E3A8A] text-white text-xs font-semibold"
                  >
                    Go to Workers &amp; Piece Rates
                  </button>
                </div>
              ) : dateProduction.length === 0 ? (
                <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-8 text-center">
                  <p className="text-sm text-slate-500 dark:text-slate-400">
                    No stitching batches logged for {selectedDate}.
                  </p>
                </div>
              ) : (
                <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 divide-y divide-slate-100 dark:divide-slate-800">
                  {dateProduction.map((entry) => {
                    const canDelete = isOwner || (isSupervisor && entry.loggedByUid === user.uid);
                    return (
                      <div
                        key={entry.id}
                        className="p-4 flex items-center justify-between gap-3"
                      >
                        <div className="min-w-0">
                          <p className="text-sm font-semibold text-slate-900 dark:text-white truncate">
                            {entry.garmentName}
                          </p>
                          <p className="mt-0.5 text-xs text-slate-500 dark:text-slate-400 truncate">
                            {entry.workerName} · {entry.workDate}
                            {entry.batchNote ? ` · ${entry.batchNote}` : ''}
                          </p>
                          <p className="mt-0.5 text-xs font-tabular text-slate-600 dark:text-slate-300">
                            {entry.piecesCount} pcs × {formatCurrency(entry.unitRate, currency)}
                          </p>
                        </div>

                        <div className="flex items-center gap-1.5 shrink-0">
                          <span className="text-sm font-bold font-tabular text-[#15803D] dark:text-emerald-400 mr-1">
                            {formatCurrency(entry.totalAmount, currency)}
                          </span>
                          <button
                            onClick={() => {
                              setEditingProduction(entry);
                              setProductionModalOpen(true);
                            }}
                            aria-label="Edit batch"
                            className="min-h-[44px] min-w-[44px] rounded-xl flex items-center justify-center text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800"
                          >
                            <Edit3 className="w-4 h-4" />
                          </button>
                          {canDelete && (
                            <button
                              onClick={() =>
                                setConfirmState({
                                  title: 'Delete Production Batch?',
                                  message: `Remove ${entry.piecesCount} pcs (${entry.garmentName}) for ${entry.workerName}?`,
                                  confirmLabel: 'Delete',
                                  destructive: true,
                                  action: async () => {
                                    await deleteProductionEntry(workshop.id, entry.id);
                                    setToast({ kind: 'ok', text: 'Production entry deleted.' });
                                  },
                                })
                              }
                              aria-label="Delete batch"
                              className="min-h-[44px] min-w-[44px] rounded-xl flex items-center justify-center text-slate-400 hover:text-[#B91C1C] hover:bg-red-50 dark:hover:bg-red-950/40"
                            >
                              <Trash2 className="w-4 h-4" />
                            </button>
                          )}
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          )}

          {/* TAB: WORKERS & PIECE RATES (OWNER / SUPERVISOR) */}
          {activeTab === 'WORKERS' && !isWorker && (
            selectedWorkerSummary ? (
              // Worker Detail View
              <div className="space-y-5">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div className="flex items-center gap-2">
                    <button
                      onClick={() => setSelectedWorkerId(null)}
                      className="min-h-[44px] min-w-[44px] rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-[#1E293B] flex items-center justify-center"
                      aria-label="Back to workers"
                    >
                      <ArrowLeft className="w-4 h-4" />
                    </button>
                    <div>
                      <h2 className="text-xl font-bold text-slate-900 dark:text-white">
                        {selectedWorkerSummary.worker.name}
                      </h2>
                      <p className="text-xs text-slate-500 dark:text-slate-400">
                        {selectedWorkerSummary.worker.skillCategory}
                        {selectedWorkerSummary.worker.phone
                          ? ` · ${selectedWorkerSummary.worker.phone}`
                          : ''}
                        {selectedWorkerSummary.worker.active ? '' : ' · Inactive'}
                      </p>
                    </div>
                  </div>

                  <div className="flex items-center gap-2 flex-wrap">
                    <button
                      onClick={() => {
                        setEditingProduction(null);
                        setModalInitialWorkerId(selectedWorkerSummary.worker.id);
                        setProductionModalOpen(true);
                      }}
                      className="min-h-[44px] px-3.5 rounded-xl bg-[#1E3A8A] dark:bg-blue-600 text-white text-xs font-semibold whitespace-nowrap shrink-0"
                    >
                      + Log Work
                    </button>
                    {isOwner && (
                      <>
                        <button
                          onClick={() => {
                            setModalInitialWorkerId(selectedWorkerSummary.worker.id);
                            setPaymentModalType('ADVANCE');
                            setPaymentModalOpen(true);
                          }}
                          className="min-h-[44px] px-3.5 rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-[#1E293B] text-xs font-semibold whitespace-nowrap shrink-0"
                        >
                          Give Advance
                        </button>
                        <button
                          onClick={() => {
                            setModalInitialWorkerId(selectedWorkerSummary.worker.id);
                            setPaymentModalType('PAYOUT');
                            setPaymentModalOpen(true);
                          }}
                          className="min-h-[44px] px-3.5 rounded-xl bg-[#15803D] text-white text-xs font-semibold whitespace-nowrap shrink-0"
                        >
                          Settle Payout
                        </button>
                        <button
                          onClick={() => {
                            setEditingWorker(selectedWorkerSummary.worker);
                            setWorkerModalOpen(true);
                          }}
                          className="min-h-[44px] px-3 rounded-xl border border-slate-300 dark:border-slate-700 text-xs font-medium whitespace-nowrap shrink-0"
                        >
                          Edit Profile
                        </button>
                      </>
                    )}
                  </div>
                </div>

                {/* Worker Ledger Breakdown */}
                <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                  <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-4">
                    <p className="text-xs text-slate-500 dark:text-slate-400">
                      Earned ({selectedWorkerSummary.totalPieces} pcs)
                    </p>
                    <p className="mt-1 text-lg font-bold font-tabular">
                      {formatCurrency(selectedWorkerSummary.totalEarned, currency)}
                    </p>
                  </div>
                  <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-4">
                    <p className="text-xs text-slate-500 dark:text-slate-400">Advances</p>
                    <p className="mt-1 text-lg font-bold font-tabular text-[#D97706] dark:text-amber-400">
                      {formatCurrency(selectedWorkerSummary.totalAdvances, currency)}
                    </p>
                  </div>
                  <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-4">
                    <p className="text-xs text-slate-500 dark:text-slate-400">Paid &amp; Deductions</p>
                    <p className="mt-1 text-lg font-bold font-tabular">
                      {formatCurrency(
                        selectedWorkerSummary.totalPaid + selectedWorkerSummary.totalDeductions,
                        currency
                      )}
                    </p>
                  </div>
                  <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-4">
                    <p className="text-xs text-slate-500 dark:text-slate-400">Net Payable</p>
                    <p
                      className={`mt-1 text-lg font-bold font-tabular ${
                        selectedWorkerSummary.netPayable > 0
                          ? 'text-[#15803D] dark:text-emerald-400'
                          : selectedWorkerSummary.netPayable < 0
                          ? 'text-[#B91C1C] dark:text-red-400'
                          : ''
                      }`}
                    >
                      {formatCurrency(selectedWorkerSummary.netPayable, currency)}
                    </p>
                  </div>
                </div>

                {/* Production History */}
                <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700">
                  <div className="px-4 py-3 border-b border-slate-100 dark:border-slate-800">
                    <h3 className="text-sm font-semibold">Stitching History</h3>
                  </div>
                  <div className="divide-y divide-slate-100 dark:divide-slate-800">
                    {production
                      .filter((p) => p.workerId === selectedWorkerSummary.worker.id)
                      .map((p) => (
                        <div key={p.id} className="px-4 py-3 flex items-center justify-between gap-3">
                          <div className="min-w-0">
                            <p className="text-sm font-medium truncate">{p.garmentName}</p>
                            <p className="text-xs text-slate-500 dark:text-slate-400 font-tabular">
                              {p.workDate} · {p.piecesCount} pcs ×{' '}
                              {formatCurrency(p.unitRate, currency)}
                              {p.batchNote ? ` · ${p.batchNote}` : ''}
                            </p>
                          </div>
                          <span className="text-sm font-semibold font-tabular text-[#15803D] dark:text-emerald-400 shrink-0">
                            +{formatCurrency(p.totalAmount, currency)}
                          </span>
                        </div>
                      ))}
                    {production.filter((p) => p.workerId === selectedWorkerSummary.worker.id).length ===
                      0 && (
                      <p className="px-4 py-6 text-xs text-slate-500 text-center">
                        No production logged for this worker yet.
                      </p>
                    )}
                  </div>
                </div>

                {/* Payments History */}
                <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700">
                  <div className="px-4 py-3 border-b border-slate-100 dark:border-slate-800">
                    <h3 className="text-sm font-semibold">Advances, Deductions &amp; Payouts</h3>
                  </div>
                  <div className="divide-y divide-slate-100 dark:divide-slate-800">
                    {payments
                      .filter((p) => p.workerId === selectedWorkerSummary.worker.id)
                      .map((p) => (
                        <div key={p.id} className="px-4 py-3 flex items-center justify-between gap-3">
                          <div className="min-w-0">
                            <p className="text-sm font-medium">
                              {p.type === 'PAYOUT'
                                ? 'Wage Payout'
                                : p.type === 'ADVANCE'
                                ? 'Cash Advance'
                                : 'Deduction'}
                            </p>
                            <p className="text-xs text-slate-500 dark:text-slate-400 font-tabular">
                              {p.transactionDate} · {p.paymentMethod}
                              {p.note ? ` · ${p.note}` : ''}
                            </p>
                          </div>
                          <span className="text-sm font-semibold font-tabular text-[#D97706] dark:text-amber-400 shrink-0">
                            -{formatCurrency(p.amount, currency)}
                          </span>
                        </div>
                      ))}
                    {payments.filter((p) => p.workerId === selectedWorkerSummary.worker.id).length ===
                      0 && (
                      <p className="px-4 py-6 text-xs text-slate-500 text-center">
                        No advances or payouts recorded for this worker yet.
                      </p>
                    )}
                  </div>
                </div>
              </div>
            ) : (
              // Roster + Piece Rates List
              <div className="space-y-5">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div className="flex items-center gap-2">
                    <button
                      onClick={() => setWorkersSubTab('WORKERS')}
                      className={`min-h-[44px] px-4 rounded-xl text-sm font-semibold whitespace-nowrap shrink-0 ${
                        workersSubTab === 'WORKERS'
                          ? 'bg-[#1E3A8A] text-white dark:bg-blue-600'
                          : 'bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700'
                      }`}
                    >
                      Job Workers ({workers.length})
                    </button>
                    <button
                      onClick={() => setWorkersSubTab('RATES')}
                      className={`min-h-[44px] px-4 rounded-xl text-sm font-semibold whitespace-nowrap shrink-0 ${
                        workersSubTab === 'RATES'
                          ? 'bg-[#1E3A8A] text-white dark:bg-blue-600'
                          : 'bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700'
                      }`}
                    >
                      Piece Rates ({rates.length})
                    </button>
                  </div>

                  {isOwner && workersSubTab === 'WORKERS' && (
                    <button
                      onClick={() => {
                        setEditingWorker(null);
                        setWorkerModalOpen(true);
                      }}
                      className="min-h-[44px] px-4 rounded-xl bg-[#1E3A8A] dark:bg-blue-600 text-white text-sm font-semibold inline-flex items-center gap-2 whitespace-nowrap shrink-0"
                    >
                      <Plus className="w-4 h-4" />
                      Add Worker
                    </button>
                  )}

                  {isOwner && workersSubTab === 'RATES' && (
                    <button
                      onClick={() => {
                        setEditingRate(null);
                        setRateModalOpen(true);
                      }}
                      className="min-h-[44px] px-4 rounded-xl bg-[#1E3A8A] dark:bg-blue-600 text-white text-sm font-semibold inline-flex items-center gap-2 whitespace-nowrap shrink-0"
                    >
                      <Plus className="w-4 h-4" />
                      Add Piece Rate
                    </button>
                  )}
                </div>

                {workersSubTab === 'WORKERS' ? (
                  <>
                    <div className="relative max-w-sm">
                      <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
                      <input
                        type="text"
                        placeholder="Search worker by name or skill..."
                        value={workerSearch}
                        onChange={(e) => setWorkerSearch(e.target.value)}
                        className="w-full min-h-[44px] pl-9 pr-3 rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-[#1E293B] text-sm"
                      />
                    </div>

                    {workerSummaries.length === 0 ? (
                      <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-8 text-center">
                        <p className="text-sm text-slate-500 dark:text-slate-400">
                          No job workers added yet.
                        </p>
                      </div>
                    ) : (
                      <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 divide-y divide-slate-100 dark:divide-slate-800">
                        {workerSummaries
                          .filter((s) => {
                            const q = workerSearch.trim().toLowerCase();
                            if (!q) return true;
                            return (
                              s.worker.name.toLowerCase().includes(q) ||
                              s.worker.skillCategory.toLowerCase().includes(q)
                            );
                          })
                          .map((s) => (
                            <button
                              key={s.worker.id}
                              onClick={() => setSelectedWorkerId(s.worker.id)}
                              className="w-full p-4 flex items-center justify-between gap-3 text-left hover:bg-slate-50 dark:hover:bg-slate-800/50 transition"
                            >
                              <div className="min-w-0">
                                <p className="text-sm font-semibold text-slate-900 dark:text-white truncate">
                                  {s.worker.name}
                                </p>
                                <p className="mt-0.5 text-xs text-slate-500 dark:text-slate-400 truncate">
                                  {s.worker.skillCategory} · {s.totalPieces} pcs stitched
                                  {!s.worker.active ? ' · Inactive' : ''}
                                </p>
                              </div>
                              <div className="text-right shrink-0">
                                <p
                                  className={`text-sm font-bold font-tabular ${
                                    s.netPayable > 0
                                      ? 'text-[#15803D] dark:text-emerald-400'
                                      : s.netPayable < 0
                                      ? 'text-[#B91C1C] dark:text-red-400'
                                      : 'text-slate-600 dark:text-slate-300'
                                  }`}
                                >
                                  {formatCurrency(s.netPayable, currency)}
                                </p>
                                <p className="text-[11px] text-slate-500 dark:text-slate-400">
                                  {s.netPayable >= 0 ? 'Net Payable' : 'Advance Balance'}
                                </p>
                              </div>
                            </button>
                          ))}
                      </div>
                    )}
                  </>
                ) : rates.length === 0 ? (
                  <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-8 text-center">
                    <p className="text-sm text-slate-500 dark:text-slate-400">
                      No garment piece rates configured yet.
                    </p>
                  </div>
                ) : (
                  <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 divide-y divide-slate-100 dark:divide-slate-800">
                    {rates.map((r) => (
                      <div key={r.id} className="p-4 flex items-center justify-between gap-3">
                        <div className="min-w-0">
                          <p className="text-sm font-semibold text-slate-900 dark:text-white truncate">
                            {r.garmentName}
                          </p>
                          <p className="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
                            {r.operationLabel} · {r.active ? 'Active' : 'Paused'}
                          </p>
                        </div>
                        <div className="flex items-center gap-2 shrink-0">
                          <span className="text-sm font-bold font-tabular">
                            {formatCurrency(r.ratePerPiece, currency)}/pc
                          </span>
                          {isOwner && (
                            <button
                              onClick={() => {
                                setEditingRate(r);
                                setRateModalOpen(true);
                              }}
                              aria-label="Edit garment rate"
                              className="min-h-[44px] min-w-[44px] rounded-xl flex items-center justify-center text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800"
                            >
                              <Edit3 className="w-4 h-4" />
                            </button>
                          )}
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            )
          )}

          {/* TAB: PAYMENTS (OWNER ONLY) */}
          {activeTab === 'PAYMENTS' && isOwner && (
            <div className="space-y-5">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div>
                  <h2 className="text-xl font-bold text-slate-900 dark:text-white">
                    Advances, Deductions &amp; Payouts
                  </h2>
                  <p className="text-xs text-slate-500 dark:text-slate-400">
                    Total Workshop Balance Due:{' '}
                    <span className="font-semibold font-tabular text-[#15803D] dark:text-emerald-400">
                      {formatCurrency(totalOutstanding, currency)}
                    </span>
                  </p>
                </div>
                <button
                  onClick={() => {
                    setModalInitialWorkerId(undefined);
                    setPaymentModalType('PAYOUT');
                    setPaymentModalOpen(true);
                  }}
                  className="min-h-[44px] px-4 rounded-xl bg-[#1E3A8A] dark:bg-blue-600 text-white text-sm font-semibold inline-flex items-center gap-2 whitespace-nowrap shrink-0"
                >
                  <Plus className="w-4 h-4" />
                  Record Payment / Advance
                </button>
              </div>

              {/* Quick Balance Settlement Cards */}
              {workerSummaries.length > 0 && (
                <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 divide-y divide-slate-100 dark:divide-slate-800">
                  <div className="px-4 py-3">
                    <h3 className="text-sm font-semibold">Worker Due Balances</h3>
                  </div>
                  {workerSummaries.map((s) => (
                    <div key={s.worker.id} className="p-4 flex items-center justify-between gap-3">
                      <div className="min-w-0">
                        <p className="text-sm font-semibold truncate">{s.worker.name}</p>
                        <p className="text-xs text-slate-500 dark:text-slate-400 font-tabular">
                          Earned {formatCurrency(s.totalEarned, currency)} · Advances{' '}
                          {formatCurrency(s.totalAdvances, currency)} · Paid{' '}
                          {formatCurrency(s.totalPaid, currency)}
                        </p>
                      </div>
                      <div className="flex items-center gap-2 shrink-0">
                        <span
                          className={`text-sm font-bold font-tabular mr-1 ${
                            s.netPayable > 0
                              ? 'text-[#15803D] dark:text-emerald-400'
                              : s.netPayable < 0
                              ? 'text-[#B91C1C] dark:text-red-400'
                              : ''
                          }`}
                        >
                          {formatCurrency(s.netPayable, currency)}
                        </span>
                        <button
                          onClick={() => {
                            setModalInitialWorkerId(s.worker.id);
                            setPaymentModalType(s.netPayable > 0 ? 'PAYOUT' : 'ADVANCE');
                            setPaymentModalOpen(true);
                          }}
                          className="min-h-[44px] px-3 rounded-xl border border-slate-300 dark:border-slate-700 text-xs font-semibold whitespace-nowrap shrink-0"
                        >
                          {s.netPayable > 0 ? 'Settle Due' : 'Advance'}
                        </button>
                      </div>
                    </div>
                  ))}
                </div>
              )}

              {/* Payment History */}
              <div className="space-y-3">
                <div className="flex items-center gap-2 flex-wrap">
                  {(['ALL', 'PAYOUT', 'ADVANCE', 'DEDUCTION'] as const).map((f) => (
                    <button
                      key={f}
                      onClick={() => setPaymentFilter(f)}
                      className={`min-h-[44px] px-3.5 rounded-xl border text-xs font-semibold whitespace-nowrap shrink-0 ${
                        paymentFilter === f
                          ? 'border-[#1E3A8A] bg-[#1E3A8A] text-white dark:border-blue-500 dark:bg-blue-600'
                          : 'border-slate-300 dark:border-slate-700 bg-white dark:bg-[#1E293B]'
                      }`}
                    >
                      {f === 'ALL'
                        ? 'All Entries'
                        : f === 'PAYOUT'
                        ? 'Payouts'
                        : f === 'ADVANCE'
                        ? 'Advances'
                        : 'Deductions'}
                    </button>
                  ))}
                </div>

                <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 divide-y divide-slate-100 dark:divide-slate-800">
                  {payments
                    .filter((p) => paymentFilter === 'ALL' || p.type === paymentFilter)
                    .map((p) => (
                      <div key={p.id} className="p-4 flex items-center justify-between gap-3">
                        <div className="min-w-0">
                          <p className="text-sm font-semibold truncate">{p.workerName}</p>
                          <p className="text-xs text-slate-500 dark:text-slate-400 font-tabular truncate">
                            {p.type === 'PAYOUT'
                              ? 'Wage Payout'
                              : p.type === 'ADVANCE'
                              ? 'Advance'
                              : 'Deduction'}{' '}
                            · {p.paymentMethod} · {p.transactionDate}
                            {p.note ? ` · ${p.note}` : ''}
                          </p>
                        </div>
                        <div className="flex items-center gap-1.5 shrink-0">
                          <span className="text-sm font-bold font-tabular">
                            {formatCurrency(p.amount, currency)}
                          </span>
                          <button
                            onClick={() =>
                              setConfirmState({
                                title: 'Delete Payment Record?',
                                message: `Delete ${formatCurrency(p.amount, currency)} ${p.type.toLowerCase()} for ${p.workerName}?`,
                                confirmLabel: 'Delete',
                                destructive: true,
                                action: async () => {
                                  await deletePaymentTransaction(workshop.id, p.id);
                                  setToast({ kind: 'ok', text: 'Payment record deleted.' });
                                },
                              })
                            }
                            aria-label="Delete payment"
                            className="min-h-[44px] min-w-[44px] rounded-xl flex items-center justify-center text-slate-400 hover:text-[#B91C1C] hover:bg-red-50 dark:hover:bg-red-950/40"
                          >
                            <Trash2 className="w-4 h-4" />
                          </button>
                        </div>
                      </div>
                    ))}
                  {payments.filter((p) => paymentFilter === 'ALL' || p.type === paymentFilter)
                    .length === 0 && (
                    <p className="p-8 text-sm text-slate-500 text-center">
                      No payment transactions recorded yet.
                    </p>
                  )}
                </div>
              </div>
            </div>
          )}

          {/* TAB: GOOGLE DRIVE BACKUP & TEAM ACCESS (OWNER ONLY) */}
          {activeTab === 'BACKUP' && isOwner && (
            <div className="space-y-6">
              <div>
                <h2 className="text-xl font-bold text-slate-900 dark:text-white">
                  Google Drive Backup &amp; Team Access
                </h2>
                <p className="text-xs text-slate-500 dark:text-slate-400">
                  Manual cloud snapshots to your Google Drive and multi-user role invitations.
                </p>
              </div>

              {/* Google Drive Manual Backup Card */}
              <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-5 space-y-4">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div>
                    <h3 className="text-base font-semibold flex items-center gap-2">
                      <Cloud className="w-5 h-5 text-[#1E3A8A] dark:text-blue-400" />
                      Google Drive Cloud Backup (Manual)
                    </h3>
                    <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
                      Last backup:{' '}
                      <span className="font-tabular">
                        {workshop.lastBackupIso
                          ? new Date(workshop.lastBackupIso).toLocaleString()
                          : 'Never'}
                      </span>
                    </p>
                  </div>

                  {!driveToken ? (
                    <button
                      onClick={handleGoogleSignIn}
                      disabled={authBusy}
                      className="min-h-[44px] px-4 rounded-xl bg-[#1E3A8A] dark:bg-blue-600 text-white text-xs font-semibold whitespace-nowrap shrink-0"
                    >
                      Connect Google Drive
                    </button>
                  ) : (
                    <div className="flex items-center gap-2 flex-wrap">
                      <button
                        onClick={() =>
                          setConfirmState({
                            title: 'Upload Manual Backup to Google Drive?',
                            message: `Save a full JSON snapshot of "${workshop.name}" (${workers.length} workers, ${production.length} production entries, ${payments.length} payments) to your "StitchLedger Backups" Drive folder.`,
                            confirmLabel: 'Upload Backup',
                            action: executeDriveUpload,
                          })
                        }
                        disabled={driveBusy}
                        className="min-h-[44px] px-4 rounded-xl bg-[#1E3A8A] dark:bg-blue-600 text-white text-xs font-semibold inline-flex items-center gap-2 whitespace-nowrap shrink-0 disabled:opacity-50"
                      >
                        <CloudUpload className="w-4 h-4" />
                        Back Up to Drive Now
                      </button>
                      <button
                        onClick={handleRefreshDriveBackups}
                        disabled={driveBusy}
                        className="min-h-[44px] px-3.5 rounded-xl border border-slate-300 dark:border-slate-700 text-xs font-semibold inline-flex items-center gap-1.5 whitespace-nowrap shrink-0"
                      >
                        <RefreshCw className={`w-3.5 h-3.5 ${driveBusy ? 'animate-spin' : ''}`} />
                        Load Snapshots
                      </button>
                    </div>
                  )}
                </div>

                {!driveToken && (
                  <p className="text-xs text-slate-600 dark:text-slate-300 bg-slate-50 dark:bg-slate-800/70 rounded-xl p-3">
                    For your security, Google Drive access tokens stay strictly in memory and clear
                    when the page reloads. Click <strong>Connect Google Drive</strong> above to
                    authorize manual upload or restore.
                  </p>
                )}

                {driveBackups.length > 0 && (
                  <div className="border-t border-slate-100 dark:border-slate-800 pt-3 divide-y divide-slate-100 dark:divide-slate-800">
                    {driveBackups.map((file) => (
                      <div
                        key={file.id}
                        className="py-2.5 flex items-center justify-between gap-3"
                      >
                        <div className="min-w-0">
                          <p className="text-xs font-semibold truncate">{file.name}</p>
                          <p className="text-[11px] text-slate-500 dark:text-slate-400 font-tabular">
                            {new Date(file.modifiedTime).toLocaleString()}
                          </p>
                        </div>
                        <button
                          onClick={() =>
                            setConfirmState({
                              title: 'Restore Backup from Google Drive?',
                              message: `Restoring "${file.name}" will replace all current workers, piece rates, production logs, and payments in "${workshop.name}".`,
                              confirmLabel: 'Restore Now',
                              destructive: true,
                              action: () => executeDriveRestore(file),
                            })
                          }
                          disabled={driveBusy}
                          className="min-h-[44px] px-3.5 rounded-xl border border-slate-300 dark:border-slate-700 text-xs font-semibold inline-flex items-center gap-1.5 whitespace-nowrap shrink-0"
                        >
                          <CloudDownload className="w-3.5 h-3.5" />
                          Restore
                        </button>
                      </div>
                    ))}
                  </div>
                )}

                <div className="pt-2 border-t border-slate-100 dark:border-slate-800 flex flex-wrap items-center gap-2">
                  <button
                    onClick={handleDownloadLocalJson}
                    className="min-h-[44px] px-3.5 rounded-xl border border-slate-300 dark:border-slate-700 text-xs font-medium inline-flex items-center gap-1.5 whitespace-nowrap shrink-0"
                  >
                    <Download className="w-3.5 h-3.5" />
                    Export Local JSON
                  </button>
                  <button
                    onClick={() => fileInputRef.current?.click()}
                    className="min-h-[44px] px-3.5 rounded-xl border border-slate-300 dark:border-slate-700 text-xs font-medium inline-flex items-center gap-1.5 whitespace-nowrap shrink-0"
                  >
                    <FileJson className="w-3.5 h-3.5" />
                    Import Local JSON
                  </button>
                  <input
                    ref={fileInputRef}
                    type="file"
                    accept="application/json,.json"
                    onChange={handleLocalFileSelected}
                    className="hidden"
                  />
                </div>
              </div>

              {/* Multi-User Team & Invites Card */}
              <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-5 space-y-4">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <h3 className="text-base font-semibold">Team Members &amp; Invites</h3>
                    <p className="text-xs text-slate-500 dark:text-slate-400">
                      Workshop Code:{' '}
                      <span className="font-tabular font-semibold">{workshop.inviteCode}</span>
                    </p>
                  </div>
                  <button
                    onClick={() => setInviteModalOpen(true)}
                    className="min-h-[44px] px-4 rounded-xl bg-[#1E3A8A] dark:bg-blue-600 text-white text-xs font-semibold inline-flex items-center gap-1.5 whitespace-nowrap shrink-0"
                  >
                    <UserPlus className="w-4 h-4" />
                    Invite Member
                  </button>
                </div>

                <div className="divide-y divide-slate-100 dark:divide-slate-800">
                  {members.map((m) => (
                    <div key={m.uid} className="py-3 flex items-center justify-between gap-3">
                      <div className="min-w-0">
                        <p className="text-sm font-semibold truncate">{m.displayName}</p>
                        <p className="text-xs text-slate-500 dark:text-slate-400 truncate">
                          {roleLabel(m.role)} · {m.email}
                          {!m.active ? ' · Disabled' : ''}
                        </p>
                      </div>
                      {m.uid !== user.uid && (
                        <button
                          onClick={async () => {
                            try {
                              await toggleMemberActive(workshop.id, m, !m.active);
                              setToast({
                                kind: 'ok',
                                text: m.active ? 'Access disabled.' : 'Access re-enabled.',
                              });
                            } catch (err) {
                              showError(err);
                            }
                          }}
                          className="min-h-[44px] px-3 rounded-xl border border-slate-300 dark:border-slate-700 text-xs font-medium whitespace-nowrap shrink-0"
                        >
                          {m.active ? 'Disable' : 'Enable'}
                        </button>
                      )}
                    </div>
                  ))}
                </div>

                {invites.length > 0 && (
                  <div className="pt-3 border-t border-slate-100 dark:border-slate-800 space-y-2">
                    <p className="text-xs font-semibold text-slate-500 dark:text-slate-400">
                      Pending Invitations
                    </p>
                    {invites.map((inv) => (
                      <div key={inv.id} className="flex items-center justify-between gap-3 py-1.5">
                        <div className="min-w-0">
                          <p className="text-xs font-semibold truncate">{inv.displayName}</p>
                          <p className="text-[11px] text-slate-500 dark:text-slate-400 truncate">
                            {roleLabel(inv.role)} · {inv.email}
                          </p>
                        </div>
                        <button
                          onClick={async () => {
                            try {
                              await revokeInvite(inv.id);
                              setToast({ kind: 'ok', text: 'Invite revoked.' });
                            } catch (err) {
                              showError(err);
                            }
                          }}
                          className="min-h-[44px] px-3 rounded-xl text-xs font-medium text-[#B91C1C] dark:text-red-400 hover:bg-red-50 dark:hover:bg-red-950/40 whitespace-nowrap shrink-0"
                        >
                          Revoke
                        </button>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>
          )}

          {/* WORKER VIEW-ONLY TABS */}
          {isWorker && activeTab === 'MY_WORK' && (
            <div className="space-y-5">
              <div>
                <h2 className="text-xl font-bold">My Stitching Work</h2>
                <p className="text-xs text-slate-500 dark:text-slate-400">
                  Read-only production log recorded by your workshop supervisors.
                </p>
              </div>

              {myWorkerSummary && (
                <div className="grid grid-cols-2 gap-3">
                  <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-4">
                    <p className="text-xs text-slate-500 dark:text-slate-400">Total Pieces</p>
                    <p className="mt-1 text-xl font-bold font-tabular">
                      {myWorkerSummary.totalPieces}
                    </p>
                  </div>
                  <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-4">
                    <p className="text-xs text-slate-500 dark:text-slate-400">Net Payable</p>
                    <p className="mt-1 text-xl font-bold font-tabular text-[#15803D] dark:text-emerald-400">
                      {formatCurrency(myWorkerSummary.netPayable, currency)}
                    </p>
                  </div>
                </div>
              )}

              <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 divide-y divide-slate-100 dark:divide-slate-800">
                {production.map((p) => (
                  <div key={p.id} className="p-4 flex items-center justify-between gap-3">
                    <div className="min-w-0">
                      <p className="text-sm font-semibold truncate">{p.garmentName}</p>
                      <p className="text-xs text-slate-500 dark:text-slate-400 font-tabular">
                        {p.workDate} · {p.piecesCount} pcs × {formatCurrency(p.unitRate, currency)}
                        {p.batchNote ? ` · ${p.batchNote}` : ''}
                      </p>
                    </div>
                    <span className="text-sm font-bold font-tabular text-[#15803D] dark:text-emerald-400 shrink-0">
                      {formatCurrency(p.totalAmount, currency)}
                    </span>
                  </div>
                ))}
                {production.length === 0 && (
                  <p className="p-8 text-sm text-slate-500 text-center">
                    No stitching batches recorded for your profile yet.
                  </p>
                )}
              </div>
            </div>
          )}

          {isWorker && activeTab === 'EARNINGS' && (
            <div className="space-y-5">
              <div>
                <h2 className="text-xl font-bold">My Earnings &amp; Payouts</h2>
                <p className="text-xs text-slate-500 dark:text-slate-400">
                  Read-only breakdown of wages earned, advances, deductions, and payouts.
                </p>
              </div>

              {myWorkerSummary && (
                <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                  <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-4">
                    <p className="text-xs text-slate-500 dark:text-slate-400">Earned</p>
                    <p className="mt-1 text-lg font-bold font-tabular">
                      {formatCurrency(myWorkerSummary.totalEarned, currency)}
                    </p>
                  </div>
                  <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-4">
                    <p className="text-xs text-slate-500 dark:text-slate-400">Advances</p>
                    <p className="mt-1 text-lg font-bold font-tabular text-[#D97706] dark:text-amber-400">
                      {formatCurrency(myWorkerSummary.totalAdvances, currency)}
                    </p>
                  </div>
                  <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-4">
                    <p className="text-xs text-slate-500 dark:text-slate-400">Paid &amp; Deductions</p>
                    <p className="mt-1 text-lg font-bold font-tabular">
                      {formatCurrency(
                        myWorkerSummary.totalPaid + myWorkerSummary.totalDeductions,
                        currency
                      )}
                    </p>
                  </div>
                  <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-4">
                    <p className="text-xs text-slate-500 dark:text-slate-400">Net Payable</p>
                    <p className="mt-1 text-lg font-bold font-tabular text-[#15803D] dark:text-emerald-400">
                      {formatCurrency(myWorkerSummary.netPayable, currency)}
                    </p>
                  </div>
                </div>
              )}

              <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 divide-y divide-slate-100 dark:divide-slate-800">
                {payments.map((p) => (
                  <div key={p.id} className="p-4 flex items-center justify-between gap-3">
                    <div className="min-w-0">
                      <p className="text-sm font-semibold">
                        {p.type === 'PAYOUT'
                          ? 'Wage Payout'
                          : p.type === 'ADVANCE'
                          ? 'Advance'
                          : 'Deduction'}
                      </p>
                      <p className="text-xs text-slate-500 dark:text-slate-400 font-tabular">
                        {p.transactionDate} · {p.paymentMethod}
                        {p.note ? ` · ${p.note}` : ''}
                      </p>
                    </div>
                    <span className="text-sm font-bold font-tabular shrink-0">
                      {formatCurrency(p.amount, currency)}
                    </span>
                  </div>
                ))}
                {payments.length === 0 && (
                  <p className="p-8 text-sm text-slate-500 text-center">
                    No advances or payouts recorded yet.
                  </p>
                )}
              </div>
            </div>
          )}

          {isWorker && activeTab === 'ACCOUNT' && (
            <div className="rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-6 space-y-4 max-w-md">
              <h2 className="text-lg font-bold">Worker Account</h2>
              <div className="space-y-1.5 text-sm">
                <p>
                  <span className="text-slate-500 dark:text-slate-400">Name:</span>{' '}
                  {myWorkerSummary?.worker.name || member.displayName}
                </p>
                <p>
                  <span className="text-slate-500 dark:text-slate-400">Workshop:</span>{' '}
                  {workshop.name}
                </p>
                <p>
                  <span className="text-slate-500 dark:text-slate-400">Role:</span>{' '}
                  {roleLabel(member.role)}
                </p>
                <p>
                  <span className="text-slate-500 dark:text-slate-400">Email:</span> {user.email}
                </p>
              </div>
              <button
                onClick={() => logout()}
                className="min-h-[44px] px-4 rounded-xl border border-slate-300 dark:border-slate-700 text-sm font-semibold inline-flex items-center gap-2"
              >
                <LogOut className="w-4 h-4" />
                Sign Out
              </button>
            </div>
          )}
        </main>
      </div>

      {/* Mobile Bottom Navigation */}
      <nav className="lg:hidden fixed bottom-0 inset-x-0 z-30 bg-white/95 dark:bg-[#1E293B]/95 backdrop-blur-xs border-t border-slate-200 dark:border-slate-800 pb-safe">
        <div
          className="grid h-16"
          style={{ gridTemplateColumns: `repeat(${navItems.length}, minmax(0, 1fr))` }}
        >
          {navItems.map((item) => {
            const active = activeTab === item.id;
            return (
              <button
                key={item.id}
                onClick={() => {
                  setActiveTab(item.id);
                  setSelectedWorkerId(null);
                }}
                className={`flex flex-col items-center justify-center gap-1 text-[11px] font-medium ${
                  active
                    ? 'text-[#1E3A8A] dark:text-blue-400 font-semibold'
                    : 'text-slate-500 dark:text-slate-400'
                }`}
              >
                {item.icon}
                <span>{item.label}</span>
              </button>
            );
          })}
        </div>
      </nav>

      {/* Modals */}
      <LogProductionModal
        open={productionModalOpen}
        currencySymbol={currency}
        workers={workers}
        rates={rates}
        editingEntry={editingProduction}
        initialWorkerId={modalInitialWorkerId}
        onClose={() => {
          setProductionModalOpen(false);
          setEditingProduction(null);
        }}
        onSubmit={async (payload) => {
          if (editingProduction) {
            await updateProductionEntry(
              workshop.id,
              editingProduction,
              payload.piecesCount,
              payload.workDate,
              payload.batchNote
            );
            setToast({ kind: 'ok', text: 'Production batch updated.' });
          } else {
            await logProductionEntry(workshop.id, user, member, payload);
            setToast({ kind: 'ok', text: 'Stitching batch logged.' });
          }
        }}
      />

      <WorkerModal
        open={workerModalOpen}
        editingWorker={editingWorker}
        onClose={() => {
          setWorkerModalOpen(false);
          setEditingWorker(null);
        }}
        onSubmit={async (payload) => {
          await saveWorker(workshop.id, payload);
          setToast({
            kind: 'ok',
            text: payload.id ? 'Worker updated.' : 'Job worker added.',
          });
        }}
      />

      <GarmentRateModal
        open={rateModalOpen}
        currencySymbol={currency}
        editingRate={editingRate}
        onClose={() => {
          setRateModalOpen(false);
          setEditingRate(null);
        }}
        onSubmit={async (payload) => {
          await saveGarmentRate(workshop.id, payload);
          setToast({
            kind: 'ok',
            text: payload.id ? 'Piece rate updated.' : 'Garment rate added.',
          });
        }}
      />

      <RecordPaymentModal
        open={paymentModalOpen}
        currencySymbol={currency}
        workers={workers}
        balancesByWorkerId={balancesByWorkerId}
        initialWorkerId={modalInitialWorkerId}
        initialType={paymentModalType}
        onClose={() => setPaymentModalOpen(false)}
        onRequestConfirm={(payload: {
          worker: WorkerProfile;
          type: PaymentType;
          amount: number;
          paymentMethod: PaymentMethod;
          transactionDate: string;
          note: string;
        }) => {
          setPaymentModalOpen(false);
          setConfirmState({
            title: `Confirm ${payload.type === 'PAYOUT' ? 'Wage Payout' : payload.type === 'ADVANCE' ? 'Cash Advance' : 'Deduction'}`,
            message: `Record ${formatCurrency(payload.amount, currency)} (${payload.paymentMethod}) for ${payload.worker.name} on ${payload.transactionDate}?`,
            confirmLabel: 'Confirm & Save',
            action: async () => {
              await recordPaymentTransaction(workshop.id, user, member, payload);
              setToast({ kind: 'ok', text: 'Payment transaction recorded.' });
            },
          });
        }}
      />

      <InviteMemberModal
        open={inviteModalOpen}
        workers={workers}
        onClose={() => setInviteModalOpen(false)}
        onSubmit={async (payload) => {
          await createOrUpdateInvite(workshop, user.uid, payload);
          setToast({ kind: 'ok', text: `Invitation created for ${payload.email}.` });
        }}
      />

      {accountModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4">
          <div className="w-full max-w-sm rounded-2xl bg-white dark:bg-[#1E293B] border border-slate-200 dark:border-slate-700 p-6 shadow-xl space-y-4">
            <h3 className="text-lg font-semibold">Workshop Account</h3>
            <div className="space-y-1.5 text-sm">
              <p>
                <span className="text-slate-500 dark:text-slate-400">Workshop:</span> {workshop.name}
              </p>
              <p>
                <span className="text-slate-500 dark:text-slate-400">Signed in as:</span>{' '}
                {user.email}
              </p>
              <p>
                <span className="text-slate-500 dark:text-slate-400">Role:</span>{' '}
                {roleLabel(member.role)}
              </p>
              {isOwner && (
                <p>
                  <span className="text-slate-500 dark:text-slate-400">Invite Code:</span>{' '}
                  <span className="font-tabular font-semibold">{workshop.inviteCode}</span>
                </p>
              )}
            </div>
            <div className="flex items-center justify-end gap-2 pt-2">
              <button
                onClick={() => setAccountModalOpen(false)}
                className="min-h-[44px] px-4 rounded-xl border border-slate-300 dark:border-slate-700 text-sm font-medium"
              >
                Close
              </button>
              <button
                onClick={() => {
                  setAccountModalOpen(false);
                  void logout();
                }}
                className="min-h-[44px] px-4 rounded-xl bg-[#B91C1C] text-white text-sm font-semibold inline-flex items-center gap-1.5"
              >
                <LogOut className="w-4 h-4" />
                Sign Out
              </button>
            </div>
          </div>
        </div>
      )}

      <ConfirmDialog
        open={!!confirmState}
        title={confirmState?.title ?? ''}
        message={confirmState?.message ?? ''}
        confirmLabel={confirmState?.confirmLabel ?? 'Confirm'}
        destructive={confirmState?.destructive}
        onCancel={() => setConfirmState(null)}
        onConfirm={() => {
          const run = confirmState?.action;
          setConfirmState(null);
          if (run) {
            run().catch((err) => showError(err));
          }
        }}
      />
    </div>
  );
}
