const net = require("net");
const tls = require("tls");

/**
 * Lightweight Redis cache client supporting:
 * 1. Upstash REST (`UPSTASH_REDIS_REST_URL` + `UPSTASH_REDIS_REST_TOKEN`)
 * 2. Standard Redis TCP/TLS (`REDIS_URL`, e.g. `redis://...` or `rediss://...`)
 * 3. Graceful in-memory TTL store fallback when Redis is unconfigured or offline.
 */
class RedisCache {
  constructor(options = {}) {
    this.redisUrl = String(options.redisUrl || "").trim();
    this.upstashUrl = String(options.upstashUrl || "").trim().replace(/\/+$/, "");
    this.upstashToken = String(options.upstashToken || "").trim();
    this.fetchImpl = typeof options.fetchImpl === "function" ? options.fetchImpl : fetch;
    this.memoryStore = new Map();
    this.hits = 0;
    this.misses = 0;
    this.errors = 0;

    if (this.upstashUrl && this.upstashToken) {
      this.backend = "upstash-rest";
    } else if (this.redisUrl) {
      this.backend = "redis-resp";
    } else {
      this.backend = "memory-fallback";
    }
  }

  status() {
    return {
      backend: this.backend,
      configured: this.backend !== "memory-fallback",
      hits: this.hits,
      misses: this.misses,
      errors: this.errors,
    };
  }

  async getJson(key) {
    const raw = await this.get(key);
    if (raw == null) {
      this.misses += 1;
      return null;
    }
    try {
      this.hits += 1;
      return JSON.parse(raw);
    } catch {
      this.misses += 1;
      return null;
    }
  }

  async setJson(key, value, ttlSeconds = 60) {
    const serialized = JSON.stringify(value);
    return this.set(key, serialized, ttlSeconds);
  }

  async get(key) {
    if (this.backend === "upstash-rest") {
      try {
        const res = await this._upstashCommand(["GET", key]);
        if (res != null) return String(res);
      } catch {
        this.errors += 1;
      }
    } else if (this.backend === "redis-resp") {
      try {
        const res = await this._respCommand(["GET", key]);
        return res == null ? null : String(res);
      } catch {
        this.errors += 1;
      }
    }
    return this._memGet(key);
  }

  async set(key, value, ttlSeconds = 60) {
    const ttl = Math.max(1, Math.round(Number(ttlSeconds) || 60));
    this._memSet(key, String(value), ttl);
    if (this.backend === "upstash-rest") {
      try {
        await this._upstashCommand(["SET", key, String(value), "EX", String(ttl)]);
        return true;
      } catch {
        this.errors += 1;
      }
    } else if (this.backend === "redis-resp") {
      try {
        await this._respCommand(["SET", key, String(value), "EX", String(ttl)]);
        return true;
      } catch {
        this.errors += 1;
      }
    }
    return true;
  }

  async del(key) {
    this.memoryStore.delete(key);
    if (this.backend === "upstash-rest") {
      try {
        await this._upstashCommand(["DEL", key]);
      } catch {
        this.errors += 1;
      }
    } else if (this.backend === "redis-resp") {
      try {
        await this._respCommand(["DEL", key]);
      } catch {
        this.errors += 1;
      }
    }
  }

  async incrementWithTtl(key, ttlSeconds = 60) {
    const ttl = Math.max(1, Math.round(Number(ttlSeconds) || 60));
    if (this.backend === "upstash-rest") {
      try {
        const count = Number(await this._upstashCommand(["INCR", key]));
        if (count === 1) {
          await this._upstashCommand(["EXPIRE", key, String(ttl)]);
        }
        return count;
      } catch {
        this.errors += 1;
      }
    } else if (this.backend === "redis-resp") {
      try {
        const count = Number(await this._respCommand(["INCR", key]));
        if (count === 1) {
          await this._respCommand(["EXPIRE", key, String(ttl)]);
        }
        return count;
      } catch {
        this.errors += 1;
      }
    }
    return this._memIncr(key, ttl);
  }

  _memGet(key) {
    const entry = this.memoryStore.get(key);
    if (!entry) return null;
    if (Date.now() > entry.expiresAt) {
      this.memoryStore.delete(key);
      return null;
    }
    return entry.value;
  }

  _memSet(key, value, ttlSeconds) {
    this.memoryStore.set(key, {
      value,
      expiresAt: Date.now() + ttlSeconds * 1000,
    });
  }

  _memIncr(key, ttlSeconds) {
    const existing = this.memoryStore.get(key);
    const now = Date.now();
    if (!existing || now > existing.expiresAt) {
      this.memoryStore.set(key, {
        value: "1",
        expiresAt: now + ttlSeconds * 1000,
      });
      return 1;
    }
    const next = (Number(existing.value) || 0) + 1;
    existing.value = String(next);
    return next;
  }

  async _upstashCommand(parts) {
    const response = await this.fetchImpl(this.upstashUrl, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${this.upstashToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify(parts),
    });
    if (!response.ok) {
      throw new Error(`Upstash HTTP ${response.status}`);
    }
    const payload = await response.json();
    if (payload && payload.error) {
      throw new Error(String(payload.error));
    }
    return payload ? payload.result : null;
  }

  _respCommand(parts) {
    return new Promise((resolve, reject) => {
      const parsed = new URL(this.redisUrl);
      const isTls = parsed.protocol === "rediss:";
      const host = parsed.hostname || "127.0.0.1";
      const port = Number(parsed.port || 6379);
      const password = parsed.password ? decodeURIComponent(parsed.password) : "";
      const username = parsed.username ? decodeURIComponent(parsed.username) : "";

      const socket = isTls
        ? tls.connect({ host, port, servername: host })
        : net.createConnection({ host, port });

      let settled = false;
      let buffer = Buffer.alloc(0);
      const queue = [];

      if (password) {
        queue.push(username ? ["AUTH", username, password] : ["AUTH", password]);
      }
      queue.push(parts);

      const finish = (err, val) => {
        if (settled) return;
        settled = true;
        socket.destroy();
        if (err) reject(err);
        else resolve(val);
      };

      socket.setTimeout(2500, () => finish(new Error("Redis command timeout")));
      socket.on("error", (err) => finish(err));

      socket.on("connect", () => {
        for (const cmd of queue) {
          socket.write(encodeRespArray(cmd));
        }
      });

      const responsesNeeded = queue.length;
      const received = [];

      socket.on("data", (chunk) => {
        buffer = Buffer.concat([buffer, chunk]);
        while (received.length < responsesNeeded) {
          const parsedFrame = tryParseResp(buffer);
          if (!parsedFrame) break;
          buffer = parsedFrame.rest;
          if (parsedFrame.error) {
            finish(new Error(parsedFrame.error));
            return;
          }
          received.push(parsedFrame.value);
        }
        if (received.length >= responsesNeeded) {
          finish(null, received[received.length - 1]);
        }
      });
    });
  }
}

function encodeRespArray(parts) {
  const chunks = [`*${parts.length}\r\n`];
  for (const part of parts) {
    const str = String(part);
    chunks.push(`$${Buffer.byteLength(str, "utf8")}\r\n${str}\r\n`);
  }
  return chunks.join("");
}

function tryParseResp(buf) {
  if (!buf || buf.length === 0) return null;
  const lineEnd = buf.indexOf("\r\n");
  if (lineEnd === -1) return null;
  const prefix = String.fromCharCode(buf[0]);
  const header = buf.slice(1, lineEnd).toString("utf8");
  let rest = buf.slice(lineEnd + 2);

  if (prefix === "+") return { value: header, rest };
  if (prefix === "-") return { error: header, rest };
  if (prefix === ":") return { value: Number(header), rest };
  if (prefix === "$") {
    const len = Number(header);
    if (len === -1) return { value: null, rest };
    if (rest.length < len + 2) return null;
    const value = rest.slice(0, len).toString("utf8");
    rest = rest.slice(len + 2);
    return { value, rest };
  }
  return { value: header, rest };
}

function createRedisCacheFromEnv() {
  return new RedisCache({
    redisUrl: process.env.REDIS_URL || "",
    upstashUrl: process.env.UPSTASH_REDIS_REST_URL || "",
    upstashToken: process.env.UPSTASH_REDIS_REST_TOKEN || "",
  });
}

module.exports = {
  RedisCache,
  createRedisCacheFromEnv,
};
