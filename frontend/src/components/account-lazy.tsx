"use client";

import dynamic from "next/dynamic";

/** The account menu and sheet are secondary UI: server-rendered, with their JS outside the route's initial bundle. */
export const AccountMenu = dynamic(() => import("./account-menu").then((m) => m.AccountMenu));
export const AccountSheet = dynamic(() => import("./account-menu").then((m) => m.AccountSheet));
