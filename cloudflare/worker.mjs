const PERIOD_SECONDS = new Map([
    ["24h", 86_400],
    ["7", 7 * 86_400],
    ["30", 30 * 86_400],
]);

const RANKING_QUERY = `
    SELECT MIN(title) AS title, MIN(artist) AS artist, COUNT(*) AS plays
    FROM play_events
    WHERE played_at > ?1 AND played_at <= ?2
    GROUP BY track_key
    ORDER BY plays DESC, track_key ASC
    LIMIT 50
`;

function json(data, status = 200, headers = {}) {
    return Response.json(data, {
        status,
        headers: {
            "Access-Control-Allow-Origin": "*",
            "Cache-Control": "no-store",
            ...headers,
        },
    });
}

export default {
    async fetch(request, env) {
        const url = new URL(request.url);
        if (url.pathname === "/api/plays" || url.pathname === "/api/account") {
            try {
                return await handlePrivateRoute(request, env, url.pathname);
            } catch (error) {
                console.error("Falha interna nas rotas do ranking", error.name);
                return json({ error: "service_unavailable" }, 503);
            }
        }
        if (url.pathname !== "/api/ranking") return json({ error: "not_found" }, 404);
        if (request.method !== "GET") {
            return json({ error: "method_not_allowed" }, 405, { Allow: "GET" });
        }

        const period = url.searchParams.get("period") ?? "30";
        const seconds = PERIOD_SECONDS.get(period);
        if (!seconds) return json({ error: "invalid_period" }, 400);

        try {
            const now = Math.floor(Date.now() / 1000);
            const { results } = await env.DB.prepare(RANKING_QUERY).bind(now - seconds, now).all();
            return json({ period, tracks: results }, 200, { "Cache-Control": "public, max-age=60" });
        } catch (error) {
            console.error("Falha na consulta do ranking", error);
            return json({ error: "ranking_unavailable" }, 503);
        }
    },
};

const INSERT_PLAY = `
    INSERT INTO play_events (event_id, account_id, track_key, title, artist, played_at)
    SELECT ?1, ?2, ?3, ?4, ?5, ?6
    WHERE NOT EXISTS (
        SELECT 1 FROM ranking_deleted_accounts WHERE account_id = ?2
    ) AND NOT EXISTS (
        SELECT 1 FROM play_events WHERE account_id = ?2 AND played_at > ?6 - 15
    )
    ON CONFLICT(event_id) DO NOTHING
`;

async function handlePrivateRoute(request, env, path) {
    const allowed = path === "/api/plays" ? ["POST"] : ["GET", "DELETE"];
    if (!allowed.includes(request.method)) {
        return json({ error: "method_not_allowed" }, 405, { Allow: allowed.join(", ") });
    }
    if (!env.SUPABASE_URL || !env.SUPABASE_PUBLISHABLE_KEY) {
        return json({ error: "auth_not_configured" }, 503);
    }

    const authorization = request.headers.get("authorization");
    if (!authorization?.startsWith("Bearer ")) return json({ error: "sign_in_required" }, 401);

    let authUrl;
    try {
        authUrl = new URL("/auth/v1/user", env.SUPABASE_URL);
        if (authUrl.protocol !== "https:" || authUrl.username || authUrl.password) {
            return json({ error: "auth_not_configured" }, 503);
        }
    } catch {
        return json({ error: "auth_not_configured" }, 503);
    }
    let verified;
    try {
        verified = await fetch(authUrl, {
            headers: { apikey: env.SUPABASE_PUBLISHABLE_KEY, Authorization: authorization },
            // Keep the authorization headers on this request only, including on older Worker runtimes.
            redirect: "manual",
            signal: AbortSignal.timeout(5000),
        });
    } catch (error) {
        console.error("Falha ao consultar a sessão no Supabase", error.name);
        return json({ error: "auth_unavailable" }, 503);
    }
    if (verified.status === 401 || verified.status === 403) {
        return json({ error: "invalid_session" }, 401);
    }
    if (!verified.ok) {
        console.error("Resposta inesperada do Supabase ao consultar a sessão", verified.status);
        return json({ error: "auth_unavailable" }, 503);
    }

    const user = await verified.json();
    const discordIdentity = Array.isArray(user.identities) &&
        user.identities.some(identity => identity?.provider === "discord");
    if (typeof user.id !== "string" ||
        !/^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/i.test(user.id) ||
        user.is_anonymous || !discordIdentity) {
        return json({ error: "discord_account_required" }, 403);
    }
    const betaEmail = env.RANKING_BETA_EMAIL?.trim().toLowerCase();
    if (betaEmail && (!user.email_confirmed_at || user.email?.toLowerCase() !== betaEmail)) {
        return json({ error: "beta_access_denied" }, 403);
    }

    const accountId = user.id;
    if (path === "/api/account") {
        if (request.method === "DELETE") return deleteAccount(env, authUrl, accountId);
        try {
            const deleting = await env.DB.prepare(
                "SELECT 1 FROM ranking_deleted_accounts WHERE account_id = ?1",
            ).bind(accountId).first();
            return json({ ok: true, deletionPending: Boolean(deleting) });
        } catch (error) {
            console.error("Falha ao consultar a tabela de contas do ranking no D1", error.name);
            return json({ error: "ranking_storage_unavailable" }, 503);
        }
    }

    const play = await readPlay(request);
    if (!play) return json({ error: "invalid_play" }, 400);
    const { eventId, title, artist } = play;
    const trackKey = JSON.stringify([normalize(title), normalize(artist)]);
    const now = Math.floor(Date.now() / 1000);
    const result = await env.DB.prepare(INSERT_PLAY)
        .bind(eventId, accountId, trackKey, title, artist, now).run();
    return json({ recorded: result.meta.changes === 1 });
}

function normalize(value) {
    return value.normalize("NFKC").replace(/\s+/g, " ").toLowerCase();
}

async function readPlay(request) {
    if (!request.headers.get("content-type")?.toLowerCase().startsWith("application/json")) return null;
    const reader = request.body?.getReader();
    if (!reader) return null;
    const decoder = new TextDecoder("utf-8", { fatal: true });
    let size = 0;
    let raw = "";
    try {
        for (;;) {
            const { done, value } = await reader.read();
            if (done) break;
            size += value.byteLength;
            if (size > 4096) return null;
            raw += decoder.decode(value, { stream: true });
        }
        const data = JSON.parse(raw + decoder.decode());
        if (!data || typeof data !== "object") return null;
        const { eventId } = data;
        const title = cleanLabel(data.title);
        const artist = cleanLabel(data.artist);
        if (typeof eventId !== "string" ||
            !/^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/i.test(eventId) ||
            !title || !artist) return null;
        return { eventId, title, artist };
    } catch {
        return null;
    } finally {
        reader.cancel().catch(() => {});
    }
}

function cleanLabel(value) {
    if (typeof value !== "string" || /[\x00-\x1f\x7f]/.test(value)) return null;
    const label = value.normalize("NFKC").trim().replace(/\s+/g, " ");
    return label.length > 0 && label.length <= 160 ? label : null;
}

async function deleteAccount(env, authUrl, accountId) {
    const key = env.SUPABASE_SERVICE_ROLE_KEY;
    if (!key) return json({ error: "deletion_unavailable" }, 503);

    // A reserva e a exclusão do histórico são atômicas, inclusive com envios simultâneos.
    await env.DB.batch([
        env.DB.prepare("INSERT OR IGNORE INTO ranking_deleted_accounts VALUES (?1)").bind(accountId),
        env.DB.prepare("DELETE FROM play_events WHERE account_id = ?1").bind(accountId),
    ]);
    const result = await fetch(new URL("/auth/v1/admin/users/" + accountId, authUrl), {
        method: "DELETE",
        headers: { apikey: key, Authorization: "Bearer " + key },
        redirect: "manual",
        signal: AbortSignal.timeout(5000),
    });
    if (!result.ok && result.status !== 404) return json({ error: "deletion_pending" }, 503);
    return json({ deleted: true });
}
