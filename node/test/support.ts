import { createServer, type IncomingHttpHeaders, type ServerResponse } from "node:http";

export interface Seen { method: string; url: string; headers: IncomingHttpHeaders; body: string }

/** Servidor local para probar los adaptadores sin red y sin claves reales. */
export async function mock(handler: (seen: Seen, res: ServerResponse) => void | Promise<void>) {
  const seen: Seen[] = [];
  const server = createServer(async (req, res) => {
    const chunks: Buffer[] = [];
    for await (const c of req) chunks.push(c as Buffer);
    const s: Seen = { method: req.method ?? "", url: req.url ?? "", headers: req.headers, body: Buffer.concat(chunks).toString("utf8") };
    seen.push(s);
    await handler(s, res);
  });
  await new Promise<void>((r) => server.listen(0, "127.0.0.1", r));
  const { port } = server.address() as { port: number };
  return { url: `http://127.0.0.1:${port}`, seen, close: () => new Promise<void>((r) => { server.closeAllConnections(); server.close(() => r()); }) };
}

export const json = (res: ServerResponse, status: number, body: unknown): void => {
  res.writeHead(status, { "content-type": "application/json" });
  res.end(JSON.stringify(body));
};

export const completion = (content: string, usage: unknown = { prompt_tokens: 12, completion_tokens: 5 }, finish = "stop") =>
  ({ choices: [{ message: { content }, finish_reason: finish }], usage });
