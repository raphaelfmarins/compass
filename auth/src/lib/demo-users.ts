export type Role = "ADMIN" | "MANAGER";

export type DemoUser = {
  email: string;
  name: string;
  roles: Role[];
};

/** Company id of the fictional customer (Varanda Retail Group). */
export const DEMO_COMPANY_ID = "varanda";

/** Shared demo accounts of the fictional customer; they sign in with a password, everyone else with Google. */
export const DEMO_USERS: readonly DemoUser[] = [
  { email: "admin@varanda.example", name: "Demo admin", roles: ["ADMIN"] },
  { email: "manager@varanda.example", name: "Demo manager", roles: ["MANAGER"] },
];

export function findDemoUser(email: string): DemoUser | undefined {
  return DEMO_USERS.find((user) => user.email === email);
}
