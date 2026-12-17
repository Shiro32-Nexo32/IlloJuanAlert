const TWITCH_LOGIN = "illojuan";
const FCM_TOPIC = "illojuan_live";

export default {
  async scheduled(event, env, ctx) {
    ctx.waitUntil(checkTwitchAndNotify(env));
  },

  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname === "/check") {
      const result = await checkTwitchAndNotify(env);
      return Response.json(result);
    }
    if (url.pathname === "/status") {
      const token = await getTwitchAccessToken(env);
      const res = await fetch(
        `https://api.twitch.tv/helix/streams?user_login=${TWITCH_LOGIN}`,
        {
          headers: {
            "Client-ID": env.TWITCH_CLIENT_ID,
            Authorization: `Bearer ${token}`
          }
        }
      );
      if (!res.ok) {
        return Response.json({ error: res.status }, { status: 502 });
      }
      const data = await res.json();
      const stream = data.data && data.data.length > 0 ? data.data[0] : null;
      return Response.json({
        is_live: Boolean(stream && stream.type === "live"),
        title: stream ? stream.title : ""
      });
    }
    if (url.pathname === "/test-alarm") {
      const res = await sendFcmTopicMessage(env, {
        event: "stream_online",
        stream_title: "Prueba desde la Nube 24/7"
      });
      return Response.json({ ok: true, fcm: res });
    }
    return new Response("IlloJuanAlert Worker activo. Usa /check o /test-alarm.", { status: 200 });
  }
};

async function checkTwitchAndNotify(env) {
  const token = await getTwitchAccessToken(env);
  const res = await fetch(
    `https://api.twitch.tv/helix/streams?user_login=${TWITCH_LOGIN}`,
    {
      headers: {
        "Client-ID": env.TWITCH_CLIENT_ID,
        Authorization: `Bearer ${token}`
      }
    }
  );

  if (!res.ok) {
    throw new Error(`Twitch API error: ${res.status} ${await res.text()}`);
  }

  const data = await res.json();
  const stream = data.data && data.data.length > 0 ? data.data[0] : null;
  const isNowLive = Boolean(stream && stream.type === "live");
  const wasLive = (await env.STATE_KV.get("is_live")) === "true";

  if (isNowLive && !wasLive) {
    await env.STATE_KV.put("is_live", "true");
    const title = stream.title || "¡IlloJuan abrió directo!";
    const fcmResult = await sendFcmTopicMessage(env, {
      event: "stream_online",
      stream_title: title
    });
    return { status: "went_live", title, fcmResult };
  }

  if (!isNowLive && wasLive) {
    await env.STATE_KV.put("is_live", "false");
    const fcmResult = await sendFcmTopicMessage(env, {
      event: "stream_offline",
      stream_title: ""
    });
    return { status: "went_offline", fcmResult };
  }

  return { status: isNowLive ? "still_live" : "still_offline" };
}

async function getTwitchAccessToken(env) {
  const cached = await env.STATE_KV.get("twitch_token", { type: "json" });
  if (cached && cached.access_token && Date.now() < cached.expires_at - 60_000) {
    return cached.access_token;
  }

  const params = new URLSearchParams({
    client_id: env.TWITCH_CLIENT_ID,
    client_secret: env.TWITCH_CLIENT_SECRET,
    grant_type: "client_credentials"
  });

  const res = await fetch("https://id.twitch.tv/oauth2/token", {
    method: "POST",
    body: params
  });

  if (!res.ok) {
    throw new Error(`Twitch OAuth error: ${res.status} ${await res.text()}`);
  }

  const json = await res.json();
  await env.STATE_KV.put(
    "twitch_token",
    JSON.stringify({
      access_token: json.access_token,
      expires_at: Date.now() + json.expires_in * 1000
    })
  );
  return json.access_token;
}

async function sendFcmTopicMessage(env, dataPayload) {
  const accessToken = await getGoogleAccessToken(env);
  const url = `https://fcm.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/messages:send`;

  const body = {
    message: {
      topic: FCM_TOPIC,
      data: dataPayload,
      android: {
        priority: "high",
        ttl: "120s"
      }
    }
  };

  const res = await fetch(url, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json"
    },
    body: JSON.stringify(body)
  });

  const text = await res.text();
  if (!res.ok) {
    throw new Error(`FCM error: ${res.status} ${text}`);
  }
  return JSON.parse(text);
}

async function getGoogleAccessToken(env) {
  const now = Math.floor(Date.now() / 1000);
  const header = base64UrlEncode(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claim = base64UrlEncode(
    JSON.stringify({
      iss: env.FIREBASE_CLIENT_EMAIL,
      scope: "https://www.googleapis.com/auth/firebase.messaging",
      aud: "https://oauth2.googleapis.com/token",
      iat: now,
      exp: now + 3600
    })
  );

  const signingInput = `${header}.${claim}`;
  const key = await importPrivateKey(env.FIREBASE_PRIVATE_KEY);
  const signature = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    key,
    new TextEncoder().encode(signingInput)
  );
  const jwt = `${signingInput}.${base64UrlEncodeBytes(new Uint8Array(signature))}`;

  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: jwt
    })
  });

  if (!res.ok) {
    throw new Error(`Google OAuth error: ${res.status} ${await res.text()}`);
  }
  const json = await res.json();
  return json.access_token;
}

async function importPrivateKey(pem) {
  const cleaned = pem
    .replace(/\\n/g, "\n")
    .replace("-----BEGIN PRIVATE KEY-----", "")
    .replace("-----END PRIVATE KEY-----", "")
    .replace(/\s+/g, "");
  const binary = Uint8Array.from(atob(cleaned), (c) => c.charCodeAt(0));
  return crypto.subtle.importKey(
    "pkcs8",
    binary.buffer,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"]
  );
}

function base64UrlEncode(str) {
  return base64UrlEncodeBytes(new TextEncoder().encode(str));
}

function base64UrlEncodeBytes(bytes) {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}
