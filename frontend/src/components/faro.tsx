import { connection } from "next/server";
import { FaroWebVitals } from "./faro-web-vitals";

/** Browser monitoring, enabled only when FARO_URL is set at runtime (read per request, not baked into the shell). */
export async function Faro() {
  await connection();
  const url = process.env.FARO_URL;
  return url ? <FaroWebVitals url={url} /> : null;
}
