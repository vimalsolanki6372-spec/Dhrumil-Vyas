import React, { useEffect, useState } from 'react';
import { X } from 'lucide-react';
import {
  formatCurrency,
  GarmentRate,
  PaymentMethod,
  PaymentType,
  ProductionEntry,
  todayIsoDate,
  WorkerProfile,
} from '../types';

interface ModalShellProps {
  open: boolean;
  title: string;
  onClose: () => void;
  children: React.ReactNode;
}

const ModalShell: React.FC<ModalShellProps> = ({ open, title, onClose, children }) => {
  if (!open) return null;
  return (
    <div className="fixed inset-0 z-50 flex items-end sm:items-center justify-center bg-black/50 backdrop-blur-xs p-0 sm:p-4">
      <div
        role="dialog"
        aria-modal="true"
        className="w-full sm:max-w-lg rounded-t-2xl sm:rounded-2xl bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 shadow-xl max-h-[90vh] flex flex-col"
      >
        <div className="flex items-center justify-between px-5 py-4 border-b border-slate-200 dark:border-slate-800">
          <h3 className="text-base font-semibold text-slate-900 dark:text-slate-100">{title}</h3>
          <button
            onClick={onClose}
            aria-label="Close modal"
            className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800"
          >
            <X className="w-5 h-5" />
          </button>
        </div>
        <div className="p-5 overflow-y-auto">{children}</div>
      </div>
    </div>
  );
};

interface LogProductionModalProps {
  open: boolean;
  currencySymbol: string;
  workers: WorkerProfile[];
  rates: GarmentRate[];
  editingEntry: ProductionEntry | null;
  initialWorkerId?: string;
  onClose: () => void;
  onSubmit: (payload: {
    worker: WorkerProfile;
    rate: GarmentRate;
    piecesCount: number;
    workDate: string;
    batchNote: string;
  }) => Promise<void>;
}

export const LogProductionModal: React.FC<LogProductionModalProps> = ({
  open,
  currencySymbol,
  workers,
  rates,
  editingEntry,
  initialWorkerId,
  onClose,
  onSubmit,
}) => {
  const activeWorkers = workers.filter((w) => w.active);
  const activeRates = rates.filter((r) => r.active);

  const [workerId, setWorkerId] = useState('');
  const [rateId, setRateId] = useState('');
  const [piecesText, setPiecesText] = useState('10');
  const [workDate, setWorkDate] = useState(todayIsoDate());
  const [batchNote, setBatchNote] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!open) return;
    setError('');
    if (editingEntry) {
      setWorkerId(editingEntry.workerId);
      setRateId(editingEntry.garmentRateId);
      setPiecesText(String(editingEntry.piecesCount));
      setWorkDate(editingEntry.workDate);
      setBatchNote(editingEntry.batchNote);
    } else {
      setWorkerId(initialWorkerId || activeWorkers[0]?.id || '');
      setRateId(activeRates[0]?.id || '');
      setPiecesText('10');
      setWorkDate(todayIsoDate());
      setBatchNote('');
    }
  }, [open, editingEntry, initialWorkerId]);

  const selectedWorker = workers.find((w) => w.id === workerId);
  const selectedRate = rates.find((r) => r.id === rateId);
  const pieces = Math.max(0, Math.floor(Number(piecesText) || 0));
  const unitRate = editingEntry ? editingEntry.unitRate : selectedRate?.ratePerPiece ?? 0;
  const totalPreview = pieces * unitRate;

  const bumpPieces = (delta: number) => {
    const next = Math.max(1, (Math.floor(Number(piecesText) || 0) || 0) + delta);
    setPiecesText(String(next));
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedWorker || !selectedRate) {
      setError('Select both a worker and a garment rate first.');
      return;
    }
    if (pieces < 1) {
      setError('Pieces count must be at least 1.');
      return;
    }
    setSaving(true);
    setError('');
    try {
      await onSubmit({
        worker: selectedWorker,
        rate: selectedRate,
        piecesCount: pieces,
        workDate,
        batchNote,
      });
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save production entry.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <ModalShell
      open={open}
      title={editingEntry ? 'Edit Production Entry' : 'Log Stitching Batch'}
      onClose={onClose}
    >
      <form onSubmit={handleSave} className="space-y-4">
        {error && (
          <div className="rounded-xl bg-red-50 dark:bg-red-950/60 border border-red-200 dark:border-red-900 px-3.5 py-2.5 text-sm text-red-700 dark:text-red-300">
            {error}
          </div>
        )}

        <div>
          <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
            Job Worker
          </label>
          <select
            value={workerId}
            disabled={!!editingEntry}
            onChange={(e) => setWorkerId(e.target.value)}
            className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm text-slate-900 dark:text-slate-100 disabled:opacity-60"
          >
            {activeWorkers.length === 0 && <option value="">No active workers</option>}
            {activeWorkers.map((w) => (
              <option key={w.id} value={w.id}>
                {w.name} ({w.skillCategory})
              </option>
            ))}
          </select>
        </div>

        <div>
          <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
            Garment &amp; Piece Rate
          </label>
          <select
            value={rateId}
            disabled={!!editingEntry}
            onChange={(e) => setRateId(e.target.value)}
            className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm text-slate-900 dark:text-slate-100 disabled:opacity-60"
          >
            {activeRates.length === 0 && <option value="">No active garment rates</option>}
            {activeRates.map((r) => (
              <option key={r.id} value={r.id}>
                {r.garmentName} — {r.operationLabel} ({formatCurrency(r.ratePerPiece, currencySymbol)}/pc)
              </option>
            ))}
          </select>
        </div>

        <div>
          <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
            Pieces Completed
          </label>
          <div className="flex items-center gap-2">
            <input
              type="number"
              min={1}
              max={100000}
              inputMode="numeric"
              value={piecesText}
              onChange={(e) => setPiecesText(e.target.value)}
              className="w-28 min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-base font-semibold font-tabular text-slate-900 dark:text-slate-100"
            />
            <div className="flex items-center gap-1.5 flex-wrap">
              {[1, 5, 10, 25].map((inc) => (
                <button
                  key={inc}
                  type="button"
                  onClick={() => bumpPieces(inc)}
                  className="min-h-[44px] px-3 rounded-xl border border-slate-300 dark:border-slate-700 text-xs font-semibold font-tabular text-slate-700 dark:text-slate-200 hover:bg-slate-100 dark:hover:bg-slate-800 whitespace-nowrap shrink-0"
                >
                  +{inc}
                </button>
              ))}
            </div>
          </div>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <div>
            <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
              Work Date
            </label>
            <input
              type="date"
              value={workDate}
              onChange={(e) => setWorkDate(e.target.value)}
              className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm font-tabular text-slate-900 dark:text-slate-100"
            />
          </div>
          <div>
            <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
              Batch / Lot Note (optional)
            </label>
            <input
              type="text"
              maxLength={200}
              placeholder="e.g. Lot #14 Blue"
              value={batchNote}
              onChange={(e) => setBatchNote(e.target.value)}
              className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm text-slate-900 dark:text-slate-100"
            />
          </div>
        </div>

        <div className="rounded-xl bg-slate-50 dark:bg-slate-800/70 border border-slate-200 dark:border-slate-700 px-4 py-3 flex items-center justify-between">
          <div>
            <p className="text-xs text-slate-500 dark:text-slate-400">Calculated Wage</p>
            <p className="text-xs text-slate-600 dark:text-slate-300 font-tabular">
              {pieces} pcs × {formatCurrency(unitRate, currencySymbol)}
            </p>
          </div>
          <p className="text-xl font-bold font-tabular text-[#15803D] dark:text-emerald-400">
            {formatCurrency(totalPreview, currencySymbol)}
          </p>
        </div>

        <div className="flex justify-end gap-2 pt-2">
          <button
            type="button"
            onClick={onClose}
            className="min-h-[44px] px-4 rounded-xl border border-slate-300 dark:border-slate-700 text-sm font-medium text-slate-700 dark:text-slate-200"
          >
            Cancel
          </button>
          <button
            type="submit"
            disabled={saving || activeWorkers.length === 0 || activeRates.length === 0}
            className="min-h-[44px] px-5 rounded-xl bg-[#1E3A8A] dark:bg-blue-600 text-white text-sm font-semibold disabled:opacity-50 whitespace-nowrap shrink-0"
          >
            {saving ? 'Saving...' : editingEntry ? 'Update Batch' : 'Save Batch'}
          </button>
        </div>
      </form>
    </ModalShell>
  );
};

interface WorkerModalProps {
  open: boolean;
  editingWorker: WorkerProfile | null;
  onClose: () => void;
  onSubmit: (payload: {
    id?: string;
    name: string;
    skillCategory: string;
    phone: string;
    email: string;
    active: boolean;
  }) => Promise<void>;
}

export const WorkerModal: React.FC<WorkerModalProps> = ({
  open,
  editingWorker,
  onClose,
  onSubmit,
}) => {
  const [name, setName] = useState('');
  const [skillCategory, setSkillCategory] = useState('Tailor');
  const [phone, setPhone] = useState('');
  const [email, setEmail] = useState('');
  const [active, setActive] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!open) return;
    setError('');
    setName(editingWorker?.name ?? '');
    setSkillCategory(editingWorker?.skillCategory ?? 'Tailor');
    setPhone(editingWorker?.phone ?? '');
    setEmail(editingWorker?.email ?? '');
    setActive(editingWorker ? editingWorker.active : true);
  }, [open, editingWorker]);

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!name.trim()) {
      setError('Worker name is required.');
      return;
    }
    setSaving(true);
    setError('');
    try {
      await onSubmit({
        id: editingWorker?.id,
        name,
        skillCategory,
        phone,
        email,
        active,
      });
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save worker.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <ModalShell
      open={open}
      title={editingWorker ? 'Edit Job Worker' : 'Add Job Worker'}
      onClose={onClose}
    >
      <form onSubmit={handleSave} className="space-y-4">
        {error && (
          <div className="rounded-xl bg-red-50 dark:bg-red-950/60 border border-red-200 dark:border-red-900 px-3.5 py-2.5 text-sm text-red-700 dark:text-red-300">
            {error}
          </div>
        )}
        <div>
          <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
            Full Name
          </label>
          <input
            type="text"
            required
            maxLength={100}
            placeholder="e.g. Ramesh Patel"
            value={name}
            onChange={(e) => setName(e.target.value)}
            className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm"
          />
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <div>
            <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
              Skill / Machine Role
            </label>
            <input
              type="text"
              maxLength={60}
              placeholder="Overlock, Singer, Master"
              value={skillCategory}
              onChange={(e) => setSkillCategory(e.target.value)}
              className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm"
            />
          </div>
          <div>
            <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
              Phone (optional)
            </label>
            <input
              type="tel"
              maxLength={24}
              placeholder="+91 98..."
              value={phone}
              onChange={(e) => setPhone(e.target.value)}
              className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm"
            />
          </div>
        </div>
        <div>
          <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
            Google Email (optional, for Worker View-Only access)
          </label>
          <input
            type="email"
            maxLength={200}
            placeholder="worker@gmail.com"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm"
          />
        </div>
        <label className="flex items-center gap-2.5 text-sm text-slate-700 dark:text-slate-300 min-h-[44px] cursor-pointer">
          <input
            type="checkbox"
            checked={active}
            onChange={(e) => setActive(e.target.checked)}
            className="w-4 h-4 rounded accent-[#1E3A8A]"
          />
          Active in workshop roster
        </label>
        <div className="flex justify-end gap-2 pt-2">
          <button
            type="button"
            onClick={onClose}
            className="min-h-[44px] px-4 rounded-xl border border-slate-300 dark:border-slate-700 text-sm font-medium"
          >
            Cancel
          </button>
          <button
            type="submit"
            disabled={saving}
            className="min-h-[44px] px-5 rounded-xl bg-[#1E3A8A] dark:bg-blue-600 text-white text-sm font-semibold disabled:opacity-50"
          >
            {saving ? 'Saving...' : 'Save Worker'}
          </button>
        </div>
      </form>
    </ModalShell>
  );
};

interface GarmentRateModalProps {
  open: boolean;
  currencySymbol: string;
  editingRate: GarmentRate | null;
  onClose: () => void;
  onSubmit: (payload: {
    id?: string;
    garmentName: string;
    operationLabel: string;
    ratePerPiece: number;
    active: boolean;
  }) => Promise<void>;
}

export const GarmentRateModal: React.FC<GarmentRateModalProps> = ({
  open,
  currencySymbol,
  editingRate,
  onClose,
  onSubmit,
}) => {
  const [garmentName, setGarmentName] = useState('');
  const [operationLabel, setOperationLabel] = useState('Full Stitch');
  const [rateText, setRateText] = useState('');
  const [active, setActive] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!open) return;
    setError('');
    setGarmentName(editingRate?.garmentName ?? '');
    setOperationLabel(editingRate?.operationLabel ?? 'Full Stitch');
    setRateText(editingRate ? String(editingRate.ratePerPiece) : '');
    setActive(editingRate ? editingRate.active : true);
  }, [open, editingRate]);

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    const rateNum = Number(rateText);
    if (!garmentName.trim()) {
      setError('Garment name is required.');
      return;
    }
    if (!Number.isFinite(rateNum) || rateNum < 0) {
      setError('Enter a valid piece rate.');
      return;
    }
    setSaving(true);
    setError('');
    try {
      await onSubmit({
        id: editingRate?.id,
        garmentName,
        operationLabel,
        ratePerPiece: rateNum,
        active,
      });
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to save garment rate.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <ModalShell
      open={open}
      title={editingRate ? 'Edit Piece Rate' : 'Add Garment Piece Rate'}
      onClose={onClose}
    >
      <form onSubmit={handleSave} className="space-y-4">
        {error && (
          <div className="rounded-xl bg-red-50 dark:bg-red-950/60 border border-red-200 dark:border-red-900 px-3.5 py-2.5 text-sm text-red-700 dark:text-red-300">
            {error}
          </div>
        )}
        <div>
          <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
            Garment / Style Name
          </label>
          <input
            type="text"
            required
            maxLength={100}
            placeholder="e.g. Cotton Kurti, Formal Shirt"
            value={garmentName}
            onChange={(e) => setGarmentName(e.target.value)}
            className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm"
          />
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <div>
            <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
              Stitching Operation
            </label>
            <input
              type="text"
              required
              maxLength={80}
              placeholder="Full Stitch, Collar, Hem"
              value={operationLabel}
              onChange={(e) => setOperationLabel(e.target.value)}
              className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm"
            />
          </div>
          <div>
            <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
              Rate per Piece ({currencySymbol})
            </label>
            <input
              type="number"
              step="0.01"
              min="0"
              required
              inputMode="decimal"
              placeholder="45"
              value={rateText}
              onChange={(e) => setRateText(e.target.value)}
              className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm font-tabular"
            />
          </div>
        </div>
        <label className="flex items-center gap-2.5 text-sm text-slate-700 dark:text-slate-300 min-h-[44px] cursor-pointer">
          <input
            type="checkbox"
            checked={active}
            onChange={(e) => setActive(e.target.checked)}
            className="w-4 h-4 rounded accent-[#1E3A8A]"
          />
          Active rate for daily production
        </label>
        <div className="flex justify-end gap-2 pt-2">
          <button
            type="button"
            onClick={onClose}
            className="min-h-[44px] px-4 rounded-xl border border-slate-300 dark:border-slate-700 text-sm font-medium"
          >
            Cancel
          </button>
          <button
            type="submit"
            disabled={saving}
            className="min-h-[44px] px-5 rounded-xl bg-[#1E3A8A] dark:bg-blue-600 text-white text-sm font-semibold disabled:opacity-50"
          >
            {saving ? 'Saving...' : 'Save Rate'}
          </button>
        </div>
      </form>
    </ModalShell>
  );
};

interface RecordPaymentModalProps {
  open: boolean;
  currencySymbol: string;
  workers: WorkerProfile[];
  balancesByWorkerId: Record<string, number>;
  initialWorkerId?: string;
  initialType?: PaymentType;
  onClose: () => void;
  onRequestConfirm: (payload: {
    worker: WorkerProfile;
    type: PaymentType;
    amount: number;
    paymentMethod: PaymentMethod;
    transactionDate: string;
    note: string;
  }) => void;
}

export const RecordPaymentModal: React.FC<RecordPaymentModalProps> = ({
  open,
  currencySymbol,
  workers,
  balancesByWorkerId,
  initialWorkerId,
  initialType = 'PAYOUT',
  onClose,
  onRequestConfirm,
}) => {
  const activeWorkers = workers.filter((w) => w.active);
  const [workerId, setWorkerId] = useState('');
  const [type, setType] = useState<PaymentType>('PAYOUT');
  const [amountText, setAmountText] = useState('');
  const [method, setMethod] = useState<PaymentMethod>('CASH');
  const [transactionDate, setTransactionDate] = useState(todayIsoDate());
  const [note, setNote] = useState('');
  const [error, setError] = useState('');

  useEffect(() => {
    if (!open) return;
    setError('');
    const wId = initialWorkerId || activeWorkers[0]?.id || '';
    setWorkerId(wId);
    setType(initialType);
    const bal = balancesByWorkerId[wId] ?? 0;
    setAmountText(initialType === 'PAYOUT' && bal > 0 ? String(bal) : '');
    setMethod('CASH');
    setTransactionDate(todayIsoDate());
    setNote('');
  }, [open, initialWorkerId, initialType]);

  const selectedWorker = workers.find((w) => w.id === workerId);
  const currentDue = balancesByWorkerId[workerId] ?? 0;

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedWorker) {
      setError('Select a worker.');
      return;
    }
    const amt = Number(amountText);
    if (!Number.isFinite(amt) || amt <= 0) {
      setError('Enter an amount greater than zero.');
      return;
    }
    onRequestConfirm({
      worker: selectedWorker,
      type,
      amount: amt,
      paymentMethod: method,
      transactionDate,
      note,
    });
  };

  return (
    <ModalShell open={open} title="Record Payment / Advance" onClose={onClose}>
      <form onSubmit={handleSubmit} className="space-y-4">
        {error && (
          <div className="rounded-xl bg-red-50 dark:bg-red-950/60 border border-red-200 dark:border-red-900 px-3.5 py-2.5 text-sm text-red-700 dark:text-red-300">
            {error}
          </div>
        )}
        <div>
          <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
            Job Worker
          </label>
          <select
            value={workerId}
            onChange={(e) => setWorkerId(e.target.value)}
            className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm"
          >
            {workers.map((w) => (
              <option key={w.id} value={w.id}>
                {w.name} (Due: {formatCurrency(balancesByWorkerId[w.id] ?? 0, currencySymbol)})
              </option>
            ))}
          </select>
        </div>

        <div>
          <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
            Transaction Type
          </label>
          <div className="grid grid-cols-3 gap-2">
            {(['PAYOUT', 'ADVANCE', 'DEDUCTION'] as PaymentType[]).map((t) => (
              <button
                key={t}
                type="button"
                onClick={() => setType(t)}
                className={`min-h-[44px] rounded-xl border text-xs font-semibold transition ${
                  type === t
                    ? 'border-[#1E3A8A] bg-[#1E3A8A] text-white dark:border-blue-500 dark:bg-blue-600'
                    : 'border-slate-300 dark:border-slate-700 text-slate-700 dark:text-slate-200'
                }`}
              >
                {t === 'PAYOUT' ? 'Wage Payout' : t === 'ADVANCE' ? 'Advance' : 'Deduction'}
              </button>
            ))}
          </div>
        </div>

        <div>
          <div className="flex items-center justify-between mb-1.5">
            <label className="text-xs font-medium text-slate-600 dark:text-slate-400">
              Amount ({currencySymbol})
            </label>
            {currentDue > 0 && (
              <button
                type="button"
                onClick={() => setAmountText(String(currentDue))}
                className="text-xs font-semibold text-[#1E3A8A] dark:text-blue-400 hover:underline"
              >
                Fill full due ({formatCurrency(currentDue, currencySymbol)})
              </button>
            )}
          </div>
          <input
            type="number"
            step="0.01"
            min="0.01"
            required
            inputMode="decimal"
            placeholder="0"
            value={amountText}
            onChange={(e) => setAmountText(e.target.value)}
            className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-base font-semibold font-tabular"
          />
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <div>
            <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
              Payment Method
            </label>
            <select
              value={method}
              onChange={(e) => setMethod(e.target.value as PaymentMethod)}
              className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm"
            >
              <option value="CASH">Cash</option>
              <option value="UPI">UPI</option>
              <option value="BANK">Bank Transfer</option>
            </select>
          </div>
          <div>
            <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
              Date
            </label>
            <input
              type="date"
              value={transactionDate}
              onChange={(e) => setTransactionDate(e.target.value)}
              className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm font-tabular"
            />
          </div>
        </div>

        <div>
          <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
            Note (optional)
          </label>
          <input
            type="text"
            maxLength={200}
            placeholder="e.g. Weekly settlement, fabric damage"
            value={note}
            onChange={(e) => setNote(e.target.value)}
            className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm"
          />
        </div>

        <div className="flex justify-end gap-2 pt-2">
          <button
            type="button"
            onClick={onClose}
            className="min-h-[44px] px-4 rounded-xl border border-slate-300 dark:border-slate-700 text-sm font-medium"
          >
            Cancel
          </button>
          <button
            type="submit"
            disabled={workers.length === 0}
            className="min-h-[44px] px-5 rounded-xl bg-[#1E3A8A] dark:bg-blue-600 text-white text-sm font-semibold disabled:opacity-50 whitespace-nowrap shrink-0"
          >
            Review &amp; Confirm
          </button>
        </div>
      </form>
    </ModalShell>
  );
};

interface InviteMemberModalProps {
  open: boolean;
  workers: WorkerProfile[];
  onClose: () => void;
  onSubmit: (payload: {
    email: string;
    displayName: string;
    role: 'SUPERVISOR' | 'WORKER';
    linkedWorkerId: string;
  }) => Promise<void>;
}

export const InviteMemberModal: React.FC<InviteMemberModalProps> = ({
  open,
  workers,
  onClose,
  onSubmit,
}) => {
  const [role, setRole] = useState<'SUPERVISOR' | 'WORKER'>('SUPERVISOR');
  const [linkedWorkerId, setLinkedWorkerId] = useState('');
  const [displayName, setDisplayName] = useState('');
  const [email, setEmail] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!open) return;
    setError('');
    setRole('SUPERVISOR');
    setLinkedWorkerId(workers[0]?.id ?? '');
    setDisplayName('');
    setEmail('');
  }, [open]);

  const handleWorkerChange = (wId: string) => {
    setLinkedWorkerId(wId);
    const w = workers.find((x) => x.id === wId);
    if (w) {
      if (!displayName) setDisplayName(w.name);
      if (w.email && !email) setEmail(w.email);
    }
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    setError('');
    try {
      await onSubmit({
        email,
        displayName,
        role,
        linkedWorkerId: role === 'WORKER' ? linkedWorkerId : '',
      });
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to send invite.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <ModalShell open={open} title="Invite Team Member" onClose={onClose}>
      <form onSubmit={handleSave} className="space-y-4">
        {error && (
          <div className="rounded-xl bg-red-50 dark:bg-red-950/60 border border-red-200 dark:border-red-900 px-3.5 py-2.5 text-sm text-red-700 dark:text-red-300">
            {error}
          </div>
        )}
        <div>
          <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
            Access Role
          </label>
          <div className="grid grid-cols-2 gap-2">
            <button
              type="button"
              onClick={() => setRole('SUPERVISOR')}
              className={`min-h-[44px] rounded-xl border px-3 text-xs font-semibold ${
                role === 'SUPERVISOR'
                  ? 'border-[#1E3A8A] bg-[#1E3A8A] text-white dark:border-blue-500 dark:bg-blue-600'
                  : 'border-slate-300 dark:border-slate-700 text-slate-700 dark:text-slate-200'
              }`}
            >
              Supervisor
            </button>
            <button
              type="button"
              onClick={() => setRole('WORKER')}
              className={`min-h-[44px] rounded-xl border px-3 text-xs font-semibold ${
                role === 'WORKER'
                  ? 'border-[#1E3A8A] bg-[#1E3A8A] text-white dark:border-blue-500 dark:bg-blue-600'
                  : 'border-slate-300 dark:border-slate-700 text-slate-700 dark:text-slate-200'
              }`}
            >
              Worker (View-Only)
            </button>
          </div>
          <p className="mt-1.5 text-xs text-slate-500 dark:text-slate-400">
            {role === 'SUPERVISOR'
              ? 'Supervisors can log and edit daily stitching batches, and view worker profiles and piece rates.'
              : 'Workers can strictly view their own logged stitching pieces, advances, and payouts.'}
          </p>
        </div>

        {role === 'WORKER' && (
          <div>
            <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
              Linked Worker Profile
            </label>
            <select
              value={linkedWorkerId}
              onChange={(e) => handleWorkerChange(e.target.value)}
              className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm"
            >
              {workers.length === 0 && <option value="">Add a worker profile first</option>}
              {workers.map((w) => (
                <option key={w.id} value={w.id}>
                  {w.name} ({w.skillCategory})
                </option>
              ))}
            </select>
          </div>
        )}

        <div>
          <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
            Member Name
          </label>
          <input
            type="text"
            required
            maxLength={100}
            placeholder="e.g. Suresh Tailor"
            value={displayName}
            onChange={(e) => setDisplayName(e.target.value)}
            className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm"
          />
        </div>

        <div>
          <label className="block text-xs font-medium text-slate-600 dark:text-slate-400 mb-1.5">
            Google Account Email
          </label>
          <input
            type="email"
            required
            maxLength={200}
            placeholder="person@gmail.com"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            className="w-full min-h-[44px] rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 px-3 text-sm"
          />
        </div>

        <div className="flex justify-end gap-2 pt-2">
          <button
            type="button"
            onClick={onClose}
            className="min-h-[44px] px-4 rounded-xl border border-slate-300 dark:border-slate-700 text-sm font-medium"
          >
            Cancel
          </button>
          <button
            type="submit"
            disabled={saving || (role === 'WORKER' && workers.length === 0)}
            className="min-h-[44px] px-5 rounded-xl bg-[#1E3A8A] dark:bg-blue-600 text-white text-sm font-semibold disabled:opacity-50"
          >
            {saving ? 'Inviting...' : 'Create Invite'}
          </button>
        </div>
      </form>
    </ModalShell>
  );
};
