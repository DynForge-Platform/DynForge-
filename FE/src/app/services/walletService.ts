import api from './api';

export interface TransactionResponse {
  id: string;
  type: string;
  status: string;
  amount: number;
  description: string;
  relatedBookingId?: string;
  createdAt: string;
}

export interface WalletResponse {
  balance: number;
  transactions: TransactionResponse[];
}

export async function getWallet(): Promise<WalletResponse> {
  const { data } = await api.get('/api/wallet');
  return data.data as WalletResponse;
}

export async function topUp(amount: number): Promise<{ txnId: string; amount: number; paymentUrl: string }> {
  // 25 s cap: without it a blocked/hung request leaves the "creating link" spinner forever.
  const { data } = await api.post('/api/wallet/topup', { amount }, { timeout: 25000 });
  return data.data;
}

/** Human message for a failed top-up, incl. the browser-side cases (extension block, timeout). */
export function topUpErrorMessage(err: any, vi = true): string {
  const serverMsg = err?.response?.data?.message;
  if (serverMsg) return serverMsg;
  if (err?.code === 'ECONNABORTED') {
    return vi
      ? 'Kết nối tới cổng thanh toán quá lâu. Hãy thử lại, tắt tiện ích chặn quảng cáo cho dynforge.tech hoặc dùng trình duyệt khác.'
      : 'The payment gateway took too long. Try again, disable ad-blockers for dynforge.tech, or use another browser.';
  }
  if (!err?.response) {
    return vi
      ? 'Trình duyệt đang chặn kết nối thanh toán. Hãy tắt tiện ích chặn quảng cáo/diệt virus cho dynforge.tech hoặc thử cửa sổ ẩn danh.'
      : 'Your browser blocked the payment request. Disable ad-blocking/antivirus extensions for dynforge.tech or try a private window.';
  }
  return vi ? 'Không thể khởi tạo cổng thanh toán PayOS.' : 'Could not start the PayOS payment.';
}

/** Confirm a PayOS payment after the buyer is redirected back to the wallet. */
export async function confirmPayos(orderCode: string): Promise<TransactionResponse> {
  const { data } = await api.post('/api/wallet/payos-confirm', null, { params: { orderCode } });
  return data.data as TransactionResponse;
}

export async function withdraw(
  amount: number,
  bankName: string,
  bankAccount: string,
): Promise<TransactionResponse> {
  const { data } = await api.post('/api/wallet/withdraw', { amount, bankName, bankAccount });
  return data.data as TransactionResponse;
}
