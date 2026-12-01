import pino from "pino";

/** Structured server-side logs. Never log tokens, names, emails or other personal data. */
export const logger = pino();
