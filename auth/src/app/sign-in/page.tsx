import { connection } from "next/server";
import { SignIn } from "@/components/sign-in/sign-in";
import { getConfig } from "@/lib/config";
import { resolveReturnTo } from "@/lib/return-to";
import { signInError } from "@/lib/sign-in-error";

type Props = {
  searchParams: Promise<{ returnTo?: string | string[]; error?: string; error_description?: string }>;
};

export default async function SignInPage({ searchParams }: Props) {
  await connection();
  const { returnTo, error, error_description } = await searchParams;
  return (
    <SignIn
      returnTo={resolveReturnTo(returnTo, getConfig().allowedOrigins)}
      error={signInError(error, error_description)}
    />
  );
}
