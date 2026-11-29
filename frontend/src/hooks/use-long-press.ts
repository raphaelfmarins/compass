"use client";

import { useRef } from "react";

const HOLD_MS = 500;
const MOVE_PX = 10;

/**
 * Touch long-press on a row: opens its action sheet and swallows the click that follows, so the row's link does not
 * navigate. Moving the finger (scrolling) cancels it.
 */
export function useLongPress(onLongPress: () => void) {
  const timer = useRef<number>(undefined);
  const fired = useRef(false);
  const start = useRef({ x: 0, y: 0 });
  const cancel = () => window.clearTimeout(timer.current);

  return {
    onPointerDown: (event: React.PointerEvent) => {
      if (event.pointerType !== "touch") return;
      fired.current = false;
      start.current = { x: event.clientX, y: event.clientY };
      timer.current = window.setTimeout(() => {
        fired.current = true;
        onLongPress();
      }, HOLD_MS);
    },
    onPointerUp: cancel,
    onPointerMove: (event: React.PointerEvent) => {
      if (Math.hypot(event.clientX - start.current.x, event.clientY - start.current.y) > MOVE_PX) cancel();
    },
    onPointerCancel: cancel,
    onContextMenu: (event: React.MouseEvent) => {
      if (fired.current) event.preventDefault();
    },
    onClickCapture: (event: React.MouseEvent) => {
      if (!fired.current) return;
      fired.current = false;
      event.preventDefault();
      event.stopPropagation();
    },
  };
}
