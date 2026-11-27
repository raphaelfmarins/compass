import { redirect } from "next/navigation";
import { POLICY_PATH } from "@/lib/policy-url";

export default function Home() {
  redirect(POLICY_PATH);
}
