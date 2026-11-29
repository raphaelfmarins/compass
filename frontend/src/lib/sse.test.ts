import { readSse, type SseEvent } from "./sse";

function streamOf(...chunks: string[]): ReadableStream<Uint8Array> {
  const encoder = new TextEncoder();
  return new ReadableStream({
    start(controller) {
      for (const chunk of chunks) controller.enqueue(encoder.encode(chunk));
      controller.close();
    },
  });
}

async function collect(stream: ReadableStream<Uint8Array>): Promise<SseEvent[]> {
  const events: SseEvent[] = [];
  for await (const event of readSse(stream)) events.push(event);
  return events;
}

describe("readSse", () => {
  it("parses named events with data split across chunks", async () => {
    const events = await collect(streamOf("event: delta\ndata: {\"text\":", "\"Hi\"}\n\n", "event: done\ndata: {}\n\n"));
    expect(events).toEqual([
      { event: "delta", data: '{"text":"Hi"}' },
      { event: "done", data: "{}" },
    ]);
  });

  it("defaults the event name, joins multi-line data, ignores comments and handles CRLF", async () => {
    const events = await collect(streamOf(": keep-alive\r\n\r\ndata: a\r\ndata: b\r\n\r\n"));
    expect(events).toEqual([{ event: "message", data: "a\nb" }]);
  });

  it("emits a final event without a trailing blank line", async () => {
    expect(await collect(streamOf("data:x"))).toEqual([{ event: "message", data: "x" }]);
  });
});
