import { redirect } from "next/navigation";
import { auth } from "@/auth";
import { SignIn } from "@/components/sign-in/sign-in";
import { isUsable } from "@/lib/access-cookie";
import { getConfig } from "@/lib/config";
import { continuePath, resolveReturnTo } from "@/lib/return-to";

type Props = { searchParams: Promise<{ returnTo?: string | string[]; error?: string }> };

export default async function SignInPage({ searchParams }: Props) {
  const { returnTo: requested, error } = await searchParams;
  const returnTo = resolveReturnTo(requested, getConfig().allowedOrigins);
  const session = await auth();
  if (isUsable({ value: session?.accessToken, expiresAt: session?.expiresAt })) redirect(continuePath(returnTo));

  return <SignIn returnTo={returnTo} failed={!!error} />;
}
