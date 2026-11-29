"use client";

import { useState } from "react";
import { applyReplyEvent, replyFromJson, type ReplyState } from "@/lib/manager";
import { readSse } from "@/lib/sse";

/**
 * Posts a message to a BFF reply route and follows the reply: pipeline progress as it streams, then the assistant
 * message (or an error). Resolves with the final state.
 */
export function useReply() {
  const [reply, setReply] = useState<ReplyState>();

  const send = async (url: string, body: unknown): Promise<ReplyState> => {
    let state: ReplyState = {};
    setReply(state);
    try {
      const response = await fetch(url, {
        method: "POST",
        headers: { "Content-Type": "application/json", Accept: "text/event-stream" },
        body: JSON.stringify(body),
      });
      if (!response.ok || !response.body) state = { error: true };
      else if (response.headers.get("Content-Type")?.includes("application/json")) state = replyFromJson(await response.json());
      else
        for await (const event of readSse(response.body)) {
          state = applyReplyEvent(state, event);
          setReply(state);
        }
    } catch {
      state = { ...state, error: true };
    }
    if (!state.message) state = { ...state, error: true };
    setReply(state);
    return state;
  };

  return { reply, send, reset: () => setReply(undefined) };
}
