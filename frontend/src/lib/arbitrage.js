function missingOfferInput({ cash, ratio, acquirerPrice }) {
  if (Number.isNaN(cash)) return '每股现金对价';
  if (ratio > 0 && !(acquirerPrice > 0)) return '收购方现价';
  if (Number.isNaN(ratio) || (acquirerPrice > 0 && !(ratio > 0))) return '换股比例';
  return null;
}

/**
 * Deal spread arithmetic. All inputs are per target share and typed in by the user.
 * A result is null while an input it needs is missing or impossible. NaN stands for text that is not a number.
 * `missing` names the input without which the offer is unknown; a half-entered stock part never counts as zero.
 */
export function dealMetrics({ price, cash, ratio, acquirerPrice, breakPrice, days, probability }) {
  const missing = missingOfferInput({ cash, ratio, acquirerPrice });
  const offer = missing ? null : (cash ?? 0) + (ratio > 0 ? ratio * acquirerPrice : 0) || null;
  const usable = offer !== null && price > 0;
  const spread = usable ? offer - price : null;
  const gross = usable ? spread / price : null;
  const annualized = usable && days > 0 ? (gross * 365) / days : null;
  const hasBreak = usable && breakPrice !== null && breakPrice >= 0 && breakPrice < Math.min(price, offer);
  // Above the offer the market expects a higher bid, so no probability can be read off.
  const breakEven = hasBreak && price <= offer ? (price - breakPrice) / (offer - breakPrice) : null;
  const downside = hasBreak ? (breakPrice - price) / price : null;
  const p = probability === null ? null : probability / 100;
  const expected = hasBreak && p !== null && p >= 0 && p <= 1 ? (p * offer + (1 - p) * breakPrice - price) / price : null;
  return { offer, spread, gross, annualized, breakEven, downside, expected, missing };
}
