"use client";

import { useCallback, useRef, useState } from "react";
import { applyReplyEvent, replyFromJson, type ReplyState } from "@/lib/manager";
import { readSse } from "@/lib/sse";

/** The final state of a send; `aborted` when `reset` stopped it, so the caller must not act on it. */
export type ReplyResult = ReplyState & { aborted?: boolean };

/**
 * Posts a message to a BFF reply route and follows the reply: pipeline progress as it streams, then the assistant
 * message (or an error). Resolves with the final state. `reset` stops a reply in flight and clears the state.
 */
export function useReply() {
  const [reply, setReply] = useState<ReplyState>();
  const controller = useRef<AbortController>(undefined);

  const send = async (url: string, body: unknown): Promise<ReplyResult> => {
    const current = new AbortController();
    controller.current = current;
    let state: ReplyState = {};
    setReply(state);
    try {
      const response = await fetch(url, {
        method: "POST",
        headers: { "Content-Type": "application/json", Accept: "text/event-stream" },
        body: JSON.stringify(body),
        signal: current.signal,
      });
      if (!response.ok || !response.body) state = { error: true };
      else if (response.headers.get("Content-Type")?.includes("application/json")) state = replyFromJson(await response.json());
      else
        for await (const event of readSse(response.body)) {
          if (current.signal.aborted) break;
          state = applyReplyEvent(state, event);
          setReply(state);
        }
    } catch {
      state = { ...state, error: true };
    }
    if (current.signal.aborted) return { ...state, aborted: true };
    if (!state.message) state = { ...state, error: true };
    setReply(state);
    return state;
  };

  const reset = useCallback(() => {
    controller.current?.abort();
    setReply(undefined);
  }, []);

  return { reply, send, reset };
}
