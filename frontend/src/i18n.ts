import type { LockingStrategy, SeatStatus } from './types';

export type Language = 'tr' | 'en';
export type ThemeMode = 'dark' | 'light';

export const translations = {
  tr: {
    brandBadge: 'Flash-Sale ACID Motoru',
    loadingEvent: 'Etkinlik yükleniyor...',
    statAvailable: 'Boş',
    statLocked: 'Kilitli',
    statBooked: 'Satılmış',
    activeUserLabel: 'Aktif Kullanıcı:',
    resetHallBtn: 'Salonu Sıfırla',
    themeToLight: '☀️ Açık Tema',
    themeToDark: '🌙 Koyu Tema',
    stageTitle: 'SAHNE • VIP KONSER ALANI',
    seatSoldShort: 'SATILDI',
    legendAvailable: 'Yeşil: Boş (AVAILABLE)',
    legendLocked: 'Sarı: Geçici Kilitli + Geri Sayım (LOCKED)',
    legendBooked: 'Kırmızı: Satılmış (BOOKED)',
    flowSectionTitle: 'Seçili Koltuk & Ödeme Akışı',
    seatLabel: 'Koltuk',
    ownerPrefix: 'İşlem Sahibi:',
    noOwnerYet: 'Henüz kimse tarafından tutulmadı',
    remainingLockTime: 'Ödeme İçin Kalan Kilit Süresi:',
    quickExpireToggle: 'Hızlı Expiration Test Modu (5 dk yerine 15 sn kilit)',
    lockSeatBtn: (user: string) => `Koltuğu Geçici Kilitle (${user})`,
    confirmSeatBtn: (user: string) => `Ödemeyi Onayla & Satın Al (${user})`,
    replayIdemBtn: 'Aynı Idempotency-Key ile Tekrar Gönder (Çift Tıklama Testi)',
    idemBoxLabel: (count: number) => `Son Onay Idempotency-Key (Tekrar Sayısı: ${count}):`,
    selectSeatPrompt: 'Haritadan bir koltuk seçin.',
    labSectionTitle: 'Eşzamanlılık (Concurrency) Laboratuvarı',
    naiveDesc: 'Kilitsiz (Hata!)',
    attackBtnWithSeat: (code: string) =>
      `Koltuk ${code} İçin 50 Eşzamanlı Kullanıcı Saldırısı Simüle Et`,
    attackBtnGeneric: '50 Eşzamanlı Kullanıcı Saldırısı Simüle Et',
    verdictDoubleBooking: (strategy: LockingStrategy, code: string, count: number) =>
      `ÇİFT SATIŞ FELAKETİ (${strategy}): Koltuk ${code} aynı anda ${count} kişiye satıldı!`,
    verdictSafeWinner: (strategy: LockingStrategy, code: string, ok: number, rej: number) =>
      `TUTARLILIK KORUNDU (${strategy}): Koltuk ${code} için sadece ${ok} başarılı, ${rej} reddedildi.`,
    verdictAlreadyTaken: (strategy: LockingStrategy, code: string, rej: number) =>
      `KOLTUK ZATEN DOLUYDU (${strategy}): Koltuk ${code} önceden tutulduğu için ${rej} isteğin tamamı güvenle reddedildi.`,
    metricSuccess: 'Başarılı İstek',
    metricRejected: 'Reddedilen İstek',
    metricDbCount: 'DB bookings Kayıt Sayısı',
    metricElapsed: 'Çarpışma Süresi',
    detailOptimistic: '@Version Çakışması ile Red:',
    detailUnavailable: 'Koltuk Dolu/Kilitli Görülüp Red:',
    detailFinalOwner: 'Koltukta Kalan Son Kişi (locked_by):',
    detailWinners: 'Bilet Kesilen Kullanıcılar:',
    noWinners: 'Yok (Koltuk önceden doluydu)',
    statusLabel: (status: SeatStatus) => {
      if (status === 'AVAILABLE') return 'AVAILABLE (BOŞ)';
      if (status === 'LOCKED') return 'LOCKED (KİLİTLİ)';
      return 'BOOKED (SATILDI)';
    },
    toastLocked: (code: string, user: string, quick: boolean) =>
      `Koltuk ${code} '${user}' için geçici kilitlendi (${quick ? '15 sn' : '5 dk'}).`,
    toastConfirmed: (code: string, bookingId: number) =>
      `Ödeme onaylandı! Koltuk ${code} kalıcı olarak satın alındı (Bilet #${bookingId}).`,
    toastIdemReplay: (count: number, bookingId: number) =>
      `Idempotency Koruması Başarılı (${count}. tekrar): Çift bilet kesilmedi, aynı Bilet #${bookingId} (200 OK) döndü!`,
    toastAttackDanger: (strategy: LockingStrategy, code: string, count: number) =>
      `ÇİFT SATIŞ HATASI (${strategy}): Koltuk ${code} aynı anda ${count} kişiye satıldı!`,
    toastAttackSafe: (strategy: LockingStrategy, ok: number, rej: number, ms: number) =>
      `Güvenli Kilitleme (${strategy}): 50 eşzamanlı istekten ${ok} başarılı, ${rej} reddedildi (${ms} ms).`,
    toastHallReset: (count: number) =>
      `Salon sıfırlandı; ${count} koltuğun tamamı tekrar boş (AVAILABLE) duruma döndürüldü.`,
    errBackendUnreachable: 'Backend sunucusuna (localhost:8080) bağlanılamadı.',
  },
  en: {
    brandBadge: 'Flash-Sale ACID Engine',
    loadingEvent: 'Loading event...',
    statAvailable: 'Available',
    statLocked: 'Locked',
    statBooked: 'Booked',
    activeUserLabel: 'Active User:',
    resetHallBtn: 'Reset Hall',
    themeToLight: '☀️ Light Mode',
    themeToDark: '🌙 Dark Mode',
    stageTitle: 'STAGE • VIP CONCERT ARENA',
    seatSoldShort: 'SOLD',
    legendAvailable: 'Green: Available (AVAILABLE)',
    legendLocked: 'Yellow: Temp Locked + Countdown (LOCKED)',
    legendBooked: 'Red: Sold (BOOKED)',
    flowSectionTitle: 'Selected Seat & Payment Flow',
    seatLabel: 'Seat',
    ownerPrefix: 'Held By:',
    noOwnerYet: 'Not held by any user yet',
    remainingLockTime: 'Remaining Lock Countdown:',
    quickExpireToggle: 'Fast Expiration Demo Mode (15s lock instead of 5m)',
    lockSeatBtn: (user: string) => `Temporarily Lock Seat (${user})`,
    confirmSeatBtn: (user: string) => `Confirm Payment & Book (${user})`,
    replayIdemBtn: 'Resend with Same Idempotency-Key (Double-Click Test)',
    idemBoxLabel: (count: number) => `Last Confirm Idempotency-Key (Replay Count: ${count}):`,
    selectSeatPrompt: 'Select a seat from the hall map.',
    labSectionTitle: 'Concurrency Control Laboratory',
    naiveDesc: 'Unlocked (Bug!)',
    attackBtnWithSeat: (code: string) =>
      `Simulate 50 Concurrent Users Attacking Seat ${code}`,
    attackBtnGeneric: 'Simulate 50 Concurrent Users Attack',
    verdictDoubleBooking: (strategy: LockingStrategy, code: string, count: number) =>
      `DOUBLE BOOKING DISASTER (${strategy}): Seat ${code} was sold to ${count} users simultaneously!`,
    verdictSafeWinner: (strategy: LockingStrategy, code: string, ok: number, rej: number) =>
      `CONSISTENCY PRESERVED (${strategy}): Seat ${code} had ${ok} winner and ${rej} safe rejections.`,
    verdictAlreadyTaken: (strategy: LockingStrategy, code: string, rej: number) =>
      `SEAT ALREADY TAKEN (${strategy}): Seat ${code} was already held; all ${rej} requests were safely rejected.`,
    metricSuccess: 'Successful Requests',
    metricRejected: 'Rejected Requests',
    metricDbCount: 'DB bookings Row Count',
    metricElapsed: 'Collision Time',
    detailOptimistic: 'Rejected via @Version Conflict:',
    detailUnavailable: 'Rejected Seeing LOCKED/BOOKED:',
    detailFinalOwner: 'Final User on Seat (locked_by):',
    detailWinners: 'Ticketed Users:',
    noWinners: 'None (Seat was already taken)',
    statusLabel: (status: SeatStatus) => status,
    toastLocked: (code: string, user: string, quick: boolean) =>
      `Seat ${code} temporarily locked for '${user}' (${quick ? '15s' : '5m'}).`,
    toastConfirmed: (code: string, bookingId: number) =>
      `Payment confirmed! Seat ${code} permanently booked (Ticket #${bookingId}).`,
    toastIdemReplay: (count: number, bookingId: number) =>
      `Idempotency Protection Verified (Replay #${count}): No duplicate charge, returned Ticket #${bookingId} (200 OK)!`,
    toastAttackDanger: (strategy: LockingStrategy, code: string, count: number) =>
      `DOUBLE BOOKING BUG (${strategy}): Seat ${code} was sold to ${count} users at once!`,
    toastAttackSafe: (strategy: LockingStrategy, ok: number, rej: number, ms: number) =>
      `Safe Locking (${strategy}): Out of 50 concurrent requests, ${ok} succeeded and ${rej} rejected (${ms} ms).`,
    toastHallReset: (count: number) =>
      `Hall reset complete; all ${count} seats returned to AVAILABLE status.`,
    errBackendUnreachable: 'Could not connect to backend server (localhost:8080).',
  },
} as const;

export function localizeServerError(rawMessage: string, lang: Language): string {
  if (lang === 'tr') {
    return rawMessage;
  }
  if (rawMessage.includes('baska bir kullanicinin sepetinde')) {
    const code = rawMessage.split(':').pop()?.trim() ?? '';
    return `This seat is currently locked in another user's cart: ${code}`;
  }
  if (rawMessage.includes('zaten satilmis') || rawMessage.includes('Bu koltuk satilmis')) {
    const code = rawMessage.split(':').pop()?.trim() ?? '';
    return `This seat has already been sold: ${code}`;
  }
  if (rawMessage.includes('serbest birakildi')) {
    const code = rawMessage.split(':').pop()?.trim() ?? '';
    return `Seat lock was not found or expired and was released: ${code}`;
  }
  if (rawMessage.includes('ayni anda baska bir kullanici tarafindan')) {
    return 'This seat is being processed by another user at the exact same moment. Please pick another seat.';
  }
  if (rawMessage.includes('Idempotency-Key daha once farkli')) {
    return 'This Idempotency-Key was previously used for a different seat or user operation.';
  }
  if (rawMessage.includes('aktif bir eszamanli saldiri simulasyonu')) {
    return 'An attack simulation is already in progress; please wait for it to finish.';
  }
  return rawMessage;
}
