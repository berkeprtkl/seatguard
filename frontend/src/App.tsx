import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  confirmBookingApi,
  fetchEvents,
  fetchSeats,
  lockSeatApi,
  resetEventHall,
  simulateAttackApi,
} from './api';
import {
  localizeServerError,
  translations,
  type Language,
  type ThemeMode,
} from './i18n';
import type {
  AttackSimulationResponse,
  EventItem,
  LockingStrategy,
  SeatItem,
} from './types';

interface LastConfirmation {
  seatId: number;
  seatNumber: string;
  userId: string;
  idempotencyKey: string;
  bookingId: number;
  replayCount: number;
}

function generateIdempotencyKey(prefix: string): string {
  const randomPart =
    typeof crypto !== 'undefined' && 'randomUUID' in crypto
      ? crypto.randomUUID()
      : `${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
  return `${prefix}-${randomPart}`;
}

function formatCountdown(lockedUntilIso: string | null, nowMs: number): string {
  if (!lockedUntilIso) {
    return '00:00';
  }
  const diffSec = Math.max(0, Math.ceil((new Date(lockedUntilIso).getTime() - nowMs) / 1000));
  const mins = Math.floor(diffSec / 60);
  const secs = diffSec % 60;
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
}

export default function App() {
  const [theme, setTheme] = useState<ThemeMode>(() => {
    const saved = window.localStorage.getItem('seatguard-theme');
    return saved === 'light' || saved === 'dark' ? saved : 'dark';
  });

  const [lang, setLang] = useState<Language>(() => {
    const saved = window.localStorage.getItem('seatguard-lang');
    return saved === 'en' || saved === 'tr' ? saved : 'tr';
  });

  const t = translations[lang];

  useEffect(() => {
    document.documentElement.setAttribute('data-theme', theme);
    window.localStorage.setItem('seatguard-theme', theme);
  }, [theme]);

  useEffect(() => {
    document.documentElement.lang = lang;
    window.localStorage.setItem('seatguard-lang', lang);
  }, [lang]);

  const [events, setEvents] = useState<EventItem[]>([]);
  const [selectedEventId, setSelectedEventId] = useState<number | null>(null);
  const [seats, setSeats] = useState<SeatItem[]>([]);
  const [selectedSeatId, setSelectedSeatId] = useState<number | null>(null);

  const [activeUser, setActiveUser] = useState<string>('user-berke');
  const [strategy, setStrategy] = useState<LockingStrategy>('PESSIMISTIC');
  const [quickExpireDemo, setQuickExpireDemo] = useState<boolean>(false);

  const [busyAction, setBusyAction] = useState<boolean>(false);
  const [toast, setToast] = useState<{ type: 'info' | 'error'; text: string } | null>(null);
  const [attackReport, setAttackReport] = useState<AttackSimulationResponse | null>(null);
  const [lastConfirmation, setLastConfirmation] = useState<LastConfirmation | null>(null);

  const [nowMs, setNowMs] = useState<number>(() => Date.now());

  useEffect(() => {
    const timer = window.setInterval(() => {
      setNowMs(Date.now());
    }, 1000);
    return () => window.clearInterval(timer);
  }, []);

  const loadSeats = useCallback(
    async (eventId: number) => {
      try {
        const data = await fetchSeats(eventId);
        setSeats(data);
        setSelectedSeatId((prev) => {
          if (prev && data.some((s) => s.id === prev)) {
            return prev;
          }
          return data.length > 0 ? data[0].id : null;
        });
      } catch (err) {
        const raw = err instanceof Error ? err.message : 'Error';
        setToast({
          type: 'error',
          text: localizeServerError(raw, lang),
        });
      }
    },
    [lang]
  );

  useEffect(() => {
    fetchEvents()
      .then((evList) => {
        setEvents(evList);
        if (evList.length > 0) {
          setSelectedEventId(evList[0].id);
          void loadSeats(evList[0].id);
        }
      })
      .catch(() => {
        setToast({
          type: 'error',
          text: translations[lang].errBackendUnreachable,
        });
      });
  }, [loadSeats, lang]);

  useEffect(() => {
    if (!selectedEventId) {
      return;
    }
    const poller = window.setInterval(() => {
      void loadSeats(selectedEventId);
    }, 2000);
    return () => window.clearInterval(poller);
  }, [selectedEventId, loadSeats]);

  const currentEvent = useMemo(
    () => events.find((e) => e.id === selectedEventId) ?? null,
    [events, selectedEventId]
  );

  const selectedSeat = useMemo(
    () => seats.find((s) => s.id === selectedSeatId) ?? null,
    [seats, selectedSeatId]
  );

  const seatRows = useMemo(() => {
    const grouped = new Map<string, SeatItem[]>();
    for (const seat of seats) {
      const rowLetter = seat.seatNumber.charAt(0);
      const list = grouped.get(rowLetter) ?? [];
      list.push(seat);
      grouped.set(rowLetter, list);
    }
    return Array.from(grouped.entries());
  }, [seats]);

  const counts = useMemo(() => {
    let available = 0;
    let locked = 0;
    let booked = 0;
    for (const s of seats) {
      if (s.status === 'AVAILABLE') available++;
      else if (s.status === 'LOCKED') locked++;
      else if (s.status === 'BOOKED') booked++;
    }
    return { available, locked, booked };
  }, [seats]);

  async function handleLockSeat() {
    if (!selectedSeat || !selectedEventId) return;
    setBusyAction(true);
    setToast(null);
    try {
      const idemKey = generateIdempotencyKey(`lock-${selectedSeat.seatNumber}`);
      const resp = await lockSeatApi({
        seatId: selectedSeat.id,
        userId: activeUser,
        strategy,
        idempotencyKey: idemKey,
        lockDurationSeconds: quickExpireDemo ? 15 : undefined,
      });
      await loadSeats(selectedEventId);
      setToast({
        type: 'info',
        text: t.toastLocked(resp.seatNumber, activeUser, quickExpireDemo),
      });
    } catch (err) {
      const raw = err instanceof Error ? err.message : 'Lock failed';
      setToast({
        type: 'error',
        text: localizeServerError(raw, lang),
      });
      await loadSeats(selectedEventId);
    } finally {
      setBusyAction(false);
    }
  }

  async function handleConfirmSeat() {
    if (!selectedSeat || !selectedEventId) return;
    setBusyAction(true);
    setToast(null);
    try {
      const confirmKey = generateIdempotencyKey(`pay-${selectedSeat.seatNumber}`);
      const resp = await confirmBookingApi({
        seatId: selectedSeat.id,
        userId: activeUser,
        idempotencyKey: confirmKey,
      });
      setLastConfirmation({
        seatId: selectedSeat.id,
        seatNumber: selectedSeat.seatNumber,
        userId: activeUser,
        idempotencyKey: confirmKey,
        bookingId: resp.bookingId,
        replayCount: 0,
      });
      await loadSeats(selectedEventId);
      setToast({
        type: 'info',
        text: t.toastConfirmed(resp.seatNumber, resp.bookingId),
      });
    } catch (err) {
      const raw = err instanceof Error ? err.message : 'Confirmation failed';
      setToast({
        type: 'error',
        text: localizeServerError(raw, lang),
      });
      await loadSeats(selectedEventId);
    } finally {
      setBusyAction(false);
    }
  }

  async function handleReplayIdempotentConfirm() {
    if (!lastConfirmation || !selectedEventId) return;
    setBusyAction(true);
    try {
      const resp = await confirmBookingApi({
        seatId: lastConfirmation.seatId,
        userId: lastConfirmation.userId,
        idempotencyKey: lastConfirmation.idempotencyKey,
      });
      const nextCount = lastConfirmation.replayCount + 1;
      setLastConfirmation({
        ...lastConfirmation,
        replayCount: nextCount,
      });
      setToast({
        type: 'info',
        text: t.toastIdemReplay(nextCount, resp.bookingId),
      });
    } catch (err) {
      const raw = err instanceof Error ? err.message : 'Replay failed';
      setToast({
        type: 'error',
        text: localizeServerError(raw, lang),
      });
    } finally {
      setBusyAction(false);
    }
  }

  async function handleSimulateAttack() {
    if (!selectedSeat || !selectedEventId) return;
    setBusyAction(true);
    setToast(null);
    try {
      const report = await simulateAttackApi({
        seatId: selectedSeat.id,
        users: 50,
        strategy,
      });
      setAttackReport(report);
      await loadSeats(selectedEventId);
      setToast({
        type: report.doubleBookingDetected ? 'error' : 'info',
        text: report.doubleBookingDetected
          ? t.toastAttackDanger(report.strategy, report.seatNumber, report.successCount)
          : t.toastAttackSafe(
              report.strategy,
              report.successCount,
              report.rejectedCount,
              report.elapsedMs
            ),
      });
    } catch (err) {
      const raw = err instanceof Error ? err.message : 'Simulation failed';
      setToast({
        type: 'error',
        text: localizeServerError(raw, lang),
      });
    } finally {
      setBusyAction(false);
    }
  }

  async function handleResetHall() {
    if (!selectedEventId) return;
    setBusyAction(true);
    try {
      const res = await resetEventHall(selectedEventId);
      setAttackReport(null);
      setLastConfirmation(null);
      await loadSeats(selectedEventId);
      setToast({
        type: 'info',
        text: t.toastHallReset(res.resetSeats),
      });
    } catch (err) {
      const raw = err instanceof Error ? err.message : 'Reset failed';
      setToast({
        type: 'error',
        text: localizeServerError(raw, lang),
      });
    } finally {
      setBusyAction(false);
    }
  }

  const matchingConfirmation =
    lastConfirmation && selectedSeat && lastConfirmation.seatId === selectedSeat.id
      ? lastConfirmation
      : null;

  const dateLocale = lang === 'tr' ? 'tr-TR' : 'en-US';

  return (
    <div className="app-shell">
      <header className="top-bar">
        <div className="brand-group">
          <h1>
            SeatGuard
            <span className="brand-badge">{t.brandBadge}</span>
          </h1>
          <p className="event-subtitle">
            {currentEvent
              ? `${currentEvent.name} • ${new Date(currentEvent.eventDate).toLocaleDateString(
                  dateLocale,
                  {
                    day: 'numeric',
                    month: 'long',
                    year: 'numeric',
                  }
                )}`
              : t.loadingEvent}
          </p>
        </div>

        <div className="header-controls">
          <div className="stat-pills">
            <span className="stat-pill green">
              <span className="dot green" /> {t.statAvailable}: {counts.available}
            </span>
            <span className="stat-pill yellow">
              <span className="dot yellow" /> {t.statLocked}: {counts.locked}
            </span>
            <span className="stat-pill red">
              <span className="dot red" /> {t.statBooked}: {counts.booked}
            </span>
          </div>

          <label className="user-select-wrap">
            <span>{t.activeUserLabel}</span>
            <select value={activeUser} onChange={(e) => setActiveUser(e.target.value)}>
              <option value="user-berke">user-berke</option>
              <option value="user-ayse">user-ayse</option>
              <option value="user-mehmet">user-mehmet</option>
            </select>
          </label>

          <button
            type="button"
            className="btn btn-neutral"
            onClick={handleResetHall}
            disabled={busyAction || !selectedEventId}
          >
            {t.resetHallBtn}
          </button>

          <button
            type="button"
            className="btn btn-neutral"
            onClick={() => setTheme((prev) => (prev === 'dark' ? 'light' : 'dark'))}
          >
            {theme === 'dark' ? t.themeToLight : t.themeToDark}
          </button>

          <button
            type="button"
            className="btn btn-neutral lang-toggle"
            onClick={() => setLang((prev) => (prev === 'tr' ? 'en' : 'tr'))}
          >
            {lang === 'tr' ? '🌐 EN' : '🌐 TR'}
          </button>
        </div>
      </header>

      {toast && (
        <div className={`banner-toast ${toast.type}`}>
          <span>{toast.text}</span>
        </div>
      )}

      <div className="workspace-grid">
        {/* LEFT PANEL: INTERACTIVE SEAT MAP */}
        <section className="card-panel">
          <div className="stage-wrapper">
            <div className="stage-arc">{t.stageTitle}</div>
          </div>

          <div className="seats-container">
            {seatRows.map(([rowLetter, rowSeats]) => {
              const leftBlock = rowSeats.slice(0, 4);
              const rightBlock = rowSeats.slice(4, 8);
              return (
                <div className="seat-row" key={rowLetter}>
                  <span className="row-label">{rowLetter}</span>

                  {leftBlock.map((seat) => (
                    <SeatTile
                      key={seat.id}
                      seat={seat}
                      isSelected={seat.id === selectedSeatId}
                      nowMs={nowMs}
                      soldLabel={t.seatSoldShort}
                      onSelect={() => setSelectedSeatId(seat.id)}
                    />
                  ))}

                  <div className="aisle-spacer" />

                  {rightBlock.map((seat) => (
                    <SeatTile
                      key={seat.id}
                      seat={seat}
                      isSelected={seat.id === selectedSeatId}
                      nowMs={nowMs}
                      soldLabel={t.seatSoldShort}
                      onSelect={() => setSelectedSeatId(seat.id)}
                    />
                  ))}
                </div>
              );
            })}
          </div>

          <div className="legend-bar">
            <div className="legend-item">
              <span className="dot green" /> {t.legendAvailable}
            </div>
            <div className="legend-item">
              <span className="dot yellow" /> {t.legendLocked}
            </div>
            <div className="legend-item">
              <span className="dot red" /> {t.legendBooked}
            </div>
          </div>
        </section>

        {/* RIGHT PANEL: SEAT INSPECTOR & 50-USER ATTACK SIMULATOR */}
        <aside className="sidebar-stack">
          <section className="card-panel">
            <div className="section-title">
              <span>{t.flowSectionTitle}</span>
            </div>

            {selectedSeat ? (
              <>
                <div className="selected-seat-header">
                  <div>
                    <div className="selected-seat-title">
                      {t.seatLabel} {selectedSeat.seatNumber} — {selectedSeat.price} ₺
                    </div>
                    <div className="selected-seat-meta">
                      {selectedSeat.lockedBy
                        ? `${t.ownerPrefix} ${selectedSeat.lockedBy}`
                        : t.noOwnerYet}
                    </div>
                  </div>
                  <span className={`status-tag ${selectedSeat.status}`}>
                    {t.statusLabel(selectedSeat.status)}
                  </span>
                </div>

                {selectedSeat.status === 'LOCKED' && (
                  <div className="countdown-box">
                    <span>{t.remainingLockTime}</span>
                    <span className="countdown-digits">
                      {formatCountdown(selectedSeat.lockedUntil, nowMs)}
                    </span>
                  </div>
                )}

                <label className="checkbox-row">
                  <input
                    type="checkbox"
                    checked={quickExpireDemo}
                    onChange={(e) => setQuickExpireDemo(e.target.checked)}
                  />
                  <span>{t.quickExpireToggle}</span>
                </label>

                <div className="action-buttons">
                  {selectedSeat.status === 'AVAILABLE' && (
                    <button
                      type="button"
                      className="btn btn-lock"
                      onClick={handleLockSeat}
                      disabled={busyAction}
                    >
                      {t.lockSeatBtn(activeUser)}
                    </button>
                  )}

                  {selectedSeat.status === 'LOCKED' && (
                    <button
                      type="button"
                      className="btn btn-confirm"
                      onClick={handleConfirmSeat}
                      disabled={busyAction}
                    >
                      {t.confirmSeatBtn(activeUser)}
                    </button>
                  )}

                  {matchingConfirmation && (
                    <button
                      type="button"
                      className="btn btn-idempotent"
                      onClick={handleReplayIdempotentConfirm}
                      disabled={busyAction}
                    >
                      {t.replayIdemBtn}
                    </button>
                  )}
                </div>

                {matchingConfirmation && (
                  <div className="idem-box">
                    <div>{t.idemBoxLabel(matchingConfirmation.replayCount)}</div>
                    <code>{matchingConfirmation.idempotencyKey}</code>
                  </div>
                )}
              </>
            ) : (
              <p className="event-subtitle">{t.selectSeatPrompt}</p>
            )}
          </section>

          <section className="card-panel">
            <div className="section-title">
              <span>{t.labSectionTitle}</span>
            </div>

            <div className="strategy-grid">
              <button
                type="button"
                className={`strategy-btn ${strategy === 'PESSIMISTIC' ? 'active' : ''}`}
                onClick={() => setStrategy('PESSIMISTIC')}
              >
                <span className="strategy-name">PESSIMISTIC</span>
                <span className="strategy-desc">FOR UPDATE</span>
              </button>

              <button
                type="button"
                className={`strategy-btn ${strategy === 'OPTIMISTIC' ? 'active' : ''}`}
                onClick={() => setStrategy('OPTIMISTIC')}
              >
                <span className="strategy-name">OPTIMISTIC</span>
                <span className="strategy-desc">@Version</span>
              </button>

              <button
                type="button"
                className={`strategy-btn naive ${strategy === 'NAIVE' ? 'active' : ''}`}
                onClick={() => setStrategy('NAIVE')}
              >
                <span className="strategy-name">NAIVE</span>
                <span className="strategy-desc">{t.naiveDesc}</span>
              </button>
            </div>

            <button
              type="button"
              className="btn btn-attack"
              onClick={handleSimulateAttack}
              disabled={busyAction || !selectedSeat}
            >
              {selectedSeat
                ? t.attackBtnWithSeat(selectedSeat.seatNumber)
                : t.attackBtnGeneric}
            </button>

            {attackReport && (
              <div className="report-card">
                <div
                  className={`report-verdict ${
                    attackReport.doubleBookingDetected
                      ? 'danger'
                      : attackReport.successCount === 0
                        ? 'neutral'
                        : 'safe'
                  }`}
                >
                  {attackReport.doubleBookingDetected
                    ? t.verdictDoubleBooking(
                        attackReport.strategy,
                        attackReport.seatNumber,
                        attackReport.successCount
                      )
                    : attackReport.successCount === 0
                      ? t.verdictAlreadyTaken(
                          attackReport.strategy,
                          attackReport.seatNumber,
                          attackReport.rejectedCount
                        )
                      : t.verdictSafeWinner(
                          attackReport.strategy,
                          attackReport.seatNumber,
                          attackReport.successCount,
                          attackReport.rejectedCount
                        )}
                </div>

                <div className="metrics-grid">
                  <div className="metric-box">
                    <div className="metric-label">{t.metricSuccess}</div>
                    <div
                      className={`metric-value ${
                        attackReport.doubleBookingDetected ? 'red' : 'green'
                      }`}
                    >
                      {attackReport.successCount} / {attackReport.totalRequests}
                    </div>
                  </div>

                  <div className="metric-box">
                    <div className="metric-label">{t.metricRejected}</div>
                    <div className="metric-value blue">{attackReport.rejectedCount}</div>
                  </div>

                  <div className="metric-box">
                    <div className="metric-label">{t.metricDbCount}</div>
                    <div
                      className={`metric-value ${
                        attackReport.dbBookingCount > 1 ? 'red' : 'green'
                      }`}
                    >
                      {attackReport.dbBookingCount}
                    </div>
                  </div>

                  <div className="metric-box">
                    <div className="metric-label">{t.metricElapsed}</div>
                    <div className="metric-value">{attackReport.elapsedMs} ms</div>
                  </div>
                </div>

                <div className="report-details">
                  <div>
                    <span>{t.detailOptimistic}</span> {attackReport.optimisticConflictCount}
                  </div>
                  <div>
                    <span>{t.detailUnavailable}</span> {attackReport.seatUnavailableCount}
                  </div>
                  <div>
                    <span>{t.detailFinalOwner}</span> {attackReport.finalLockedBy ?? '-'}
                  </div>
                  <div>
                    <span>{t.detailWinners}</span>{' '}
                    {attackReport.winningUsers.length > 0
                      ? attackReport.winningUsers.join(', ')
                      : t.noWinners}
                  </div>
                </div>
              </div>
            )}
          </section>
        </aside>
      </div>
    </div>
  );
}

function SeatTile(props: {
  seat: SeatItem;
  isSelected: boolean;
  nowMs: number;
  soldLabel: string;
  onSelect: () => void;
}) {
  const { seat, isSelected, nowMs, soldLabel, onSelect } = props;
  const statusClass =
    seat.status === 'AVAILABLE'
      ? 'status-available'
      : seat.status === 'LOCKED'
        ? 'status-locked'
        : 'status-booked';

  return (
    <button
      type="button"
      className={`seat-tile ${statusClass} ${isSelected ? 'is-selected' : ''}`}
      onClick={onSelect}
      title={`${seat.seatNumber} (${seat.status}) - ${seat.price} TL`}
    >
      <span className="seat-code">{seat.seatNumber}</span>
      {seat.status === 'LOCKED' ? (
        <span className="seat-timer">{formatCountdown(seat.lockedUntil, nowMs)}</span>
      ) : (
        <span className="seat-sub">
          {seat.status === 'AVAILABLE' ? `${seat.price}₺` : soldLabel}
        </span>
      )}
    </button>
  );
}
