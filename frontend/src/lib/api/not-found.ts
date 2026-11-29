import "server-only";
import { notFound } from "next/navigation";
import { ApiError } from "./client";

/** A missing (404) or malformed (400) id is the not-found page, not an error. Use as `.catch(notFoundOn404)`. */
export function notFoundOn404(error: unknown): never {
  if (error instanceof ApiError && (error.status === 404 || error.status === 400)) notFound();
  throw error;
}
