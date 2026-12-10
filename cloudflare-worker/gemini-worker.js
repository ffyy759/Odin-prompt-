/**
 * Odin Prompt Gemini Vision Image-to-Prompt Reverse-Engineering Proxy
 * Cloudflare Worker with Tiered Model & Key Rotation
 * 
 * Free Tier: 100,000 requests/day on Cloudflare, 0 risk of charges.
 * Proxies image-to-prompt requests to Google Generative Language (Gemini) REST API.
 * 
 * Security: Requires valid Firebase ID token (Anonymous or Authenticated) via Authorization header.
 * Rate Limiting: Per-UID rate limit defense-in-depth (10/day for VIP, 1/day for Free).
 * 
 * Model Tiers:
 * - TIER_A_MODEL = "gemini-3.6-flash" (Higher quality, ~20 requests/day per key)
 * - TIER_B_MODEL = "gemini-3.1-flash-lite" (Lower quality, ~500 requests/day per key)
 * 
 * API Key Pool:
 * - Reads comma-separated GEMINI_API_KEYS secret containing 5 keys.
 */

const TIER_A_MODEL = "gemini-3.6-flash";
const TIER_B_MODEL = "gemini-3.1-flash-lite";

const GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models";
const FIREBASE_API_KEY_FALLBACK = "AIzaSyAazD1biot1SGr6xuSurb5tQH7N5jC_D38";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "POST, GET, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Authorization, X-User-Tier",
};

// In-memory rate limit store fallback if Cloudflare KV is not bound
const inMemoryDailyUsage = new Map();

/**
 * Checks and increments daily usage for the given UID.
 * Defense-in-depth limit: 10/day for VIP, 1/day for Free tier.
 */
async function checkDailyRateLimit(env, uid, isVip) {
  const maxAllowed = isVip ? 10 : 1;
  const todayDateStr = new Date().toISOString().slice(0, 10); // YYYY-MM-DD (UTC)
  const rateLimitKey = `rate_limit:${todayDateStr}:${uid}`;

  // 1. Try Cloudflare KV if bound in env (e.g. env.RATE_LIMIT_KV or env.KV)
  const kv = env.RATE_LIMIT_KV || env.KV;
  if (kv && typeof kv.get === "function") {
    try {
      const rawCount = await kv.get(rateLimitKey);
      const currentCount = rawCount ? parseInt(rawCount, 10) : 0;
      if (currentCount >= maxAllowed) {
        return {
          allowed: false,
          current: currentCount,
          max: maxAllowed
        };
      }
      await kv.put(rateLimitKey, (currentCount + 1).toString(), { expirationTtl: 172800 });
      return { allowed: true, current: currentCount + 1, max: maxAllowed };
    } catch (e) {
      console.warn("[Gemini Proxy] KV rate limit check failed, falling back to memory:", e.message);
    }
  }

  // 2. In-memory fallback
  const currentCount = inMemoryDailyUsage.get(rateLimitKey) || 0;
  if (currentCount >= maxAllowed) {
    return {
      allowed: false,
      current: currentCount,
      max: maxAllowed
    };
  }
  inMemoryDailyUsage.set(rateLimitKey, currentCount + 1);

  // Clean stale keys if map grows large
  if (inMemoryDailyUsage.size > 5000) {
    for (const [k] of inMemoryDailyUsage.entries()) {
      if (!k.startsWith(`rate_limit:${todayDateStr}:`)) {
        inMemoryDailyUsage.delete(k);
      }
    }
  }

  return { allowed: true, current: currentCount + 1, max: maxAllowed };
}

/**
 * Verifies that the caller provided a valid Firebase ID token (anonymous or authenticated).
 */
async function verifyUserToken(request, env) {
  const authHeader = request.headers.get("Authorization") || "";
  if (!authHeader.startsWith("Bearer ")) {
    return {
      authorized: false,
      status: 401,
      error: "Unauthorized: Missing or invalid Authorization header. Expected 'Authorization: Bearer <idToken>'."
    };
  }

  const idToken = authHeader.substring(7).trim();
  if (!idToken) {
    return {
      authorized: false,
      status: 401,
      error: "Unauthorized: Empty Bearer token."
    };
  }

  const apiKey = env.FIREBASE_API_KEY || FIREBASE_API_KEY_FALLBACK;

  try {
    const verifyRes = await fetch(
      `https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=${apiKey}`,
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ idToken })
      }
    );

    if (!verifyRes.ok) {
      const errData = await verifyRes.json().catch(() => ({}));
      return {
        authorized: false,
        status: 401,
        error: `Unauthorized: Invalid or expired Firebase ID token (${errData.error?.message || verifyRes.statusText}).`
      };
    }

    const data = await verifyRes.json();
    const user = data.users?.[0];
    const uid = user?.localId;
    if (!uid) {
      return {
        authorized: false,
        status: 401,
        error: "Unauthorized: Could not determine user ID from token."
      };
    }

    return { authorized: true, uid };
  } catch (err) {
    return {
      authorized: false,
      status: 500,
      error: `Internal error during token verification: ${err.message}`
    };
  }
}

export default {
  async fetch(request, env, ctx) {
    // 1. Handle CORS preflight
    if (request.method === "OPTIONS") {
      return new Response(null, { headers: corsHeaders, status: 204 });
    }

    // 2. Health check endpoint (GET in browser)
    if (request.method === "GET") {
      return new Response(
        JSON.stringify({
          status: "online",
          service: "Odin Prompt Gemini Vision Image-to-Prompt Proxy",
          security: "Firebase ID Token (Anonymous/Authenticated) required",
          tierAModel: TIER_A_MODEL,
          tierBModel: TIER_B_MODEL,
          vipRouting: "TIER_A (key k) -> TIER_B (key k) -> next key",
          freeRouting: "TIER_B (key k) -> next key",
          supportedFormats: [
            "midjourney", "flux", "gpt_image", "gemini", "imagen",
            "stable_diffusion", "sdxl", "ideogram", "adobe_firefly",
            "leonardo_ai", "recraft", "dalle", "kandinsky", "playground_ai"
          ]
        }),
        { headers: { ...corsHeaders, "Content-Type": "application/json" } }
      );
    }

    if (request.method !== "POST") {
      return new Response(
        JSON.stringify({ error: "Method not allowed. Send a POST request with image data." }),
        { status: 405, headers: { ...corsHeaders, "Content-Type": "application/json" } }
      );
    }

    // 3. Security: Verify Firebase ID Token
    const authResult = await verifyUserToken(request, env);
    if (!authResult.authorized) {
      return new Response(
        JSON.stringify({ error: authResult.error }),
        { status: authResult.status, headers: { ...corsHeaders, "Content-Type": "application/json" } }
      );
    }

    try {
      // 4. Retrieve and parse Gemini API key pool
      const rawKeys = env.GEMINI_API_KEYS || env.GEMINI_API_KEY || "";
      const apiKeys = rawKeys
        .split(",")
        .map(k => k.trim())
        .filter(Boolean);

      if (apiKeys.length === 0) {
        return new Response(
          JSON.stringify({
            error: "Missing GEMINI_API_KEYS secret in Cloudflare Worker environment. Please configure a comma-separated list of Gemini API keys under Settings > Variables and Secrets."
          }),
          { status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" } }
        );
      }

      // 5. Parse incoming JSON or multipart/form-data payload
      let imageBase64 = "";
      let targetFormat = "gemini_chatgpt";
      let mimeType = "image/jpeg";
      let isVip = false;

      const userTierHeader = (request.headers.get("x-user-tier") || "").toLowerCase();
      if (userTierHeader === "vip" || userTierHeader === "subscriber") {
        isVip = true;
      }

      const contentType = request.headers.get("content-type") || "";
      if (contentType.includes("application/json")) {
        const body = await request.json();
        imageBase64 = body.imageBase64 || body.image || body.file || "";
        if (body.targetFormat) targetFormat = body.targetFormat.toLowerCase().trim();
        if (body.mimeType) mimeType = body.mimeType;
        if (body.isVip === true || body.isVipUser === true || body.isSubscriber === true || body.tier === "vip") {
          isVip = true;
        }
      } else if (contentType.includes("multipart/form-data") || contentType.includes("application/x-www-form-urlencoded")) {
        const formData = await request.formData();
        imageBase64 = formData.get("imageBase64") || formData.get("image") || formData.get("file") || "";
        if (formData.get("targetFormat")) targetFormat = formData.get("targetFormat").toLowerCase().trim();
        if (formData.get("mimeType")) mimeType = formData.get("mimeType");
        const formVip = formData.get("isVip") || formData.get("isVipUser") || formData.get("tier");
        if (formVip === "true" || formVip === "vip") {
          isVip = true;
        }
      } else {
        try {
          const body = await request.json();
          imageBase64 = body.imageBase64 || body.image || body.file || "";
          if (body.targetFormat) targetFormat = body.targetFormat.toLowerCase().trim();
          if (body.mimeType) mimeType = body.mimeType;
          if (body.isVip === true || body.isVipUser === true || body.isSubscriber === true || body.tier === "vip") {
            isVip = true;
          }
        } catch (_) {}
      }

      // 6. Security Defense-in-depth: Per-UID rate limit check
      const rateResult = await checkDailyRateLimit(env, authResult.uid, isVip);
      if (!rateResult.allowed) {
        return new Response(
          JSON.stringify({
            error: "Daily generation limit reached for your account. Please upgrade or try again tomorrow.",
            status: 429,
            limit: rateResult.max,
            current: rateResult.current
          }),
          { status: 429, headers: { ...corsHeaders, "Content-Type": "application/json" } }
        );
      }

      if (!imageBase64) {
        return new Response(
          JSON.stringify({ error: "Missing required 'imageBase64' or 'image' field in request body." }),
          { status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" } }
        );
      }

      // Strip data URI prefix if present
      if (imageBase64.includes(",")) {
        const parts = imageBase64.split(",");
        if (parts[0].includes("image/")) {
          const mimeMatch = parts[0].match(/:(image\/[a-zA-Z0-9.+_-]+);/);
          if (mimeMatch) mimeType = mimeMatch[1];
        }
        imageBase64 = parts[1];
      }

      // 7. Build system instruction based on requested targetFormat
      const MODEL_INSTRUCTIONS = {
        midjourney: {
          system: "You are an elite Midjourney v6.1 prompt engineer. Analyze the image and output an exact prompt engineered to recreate it in Midjourney. Include subject details, artistic medium/film stock (e.g. 35mm photograph, octane 3D render), camera lens, angle, lighting setup, textures, and append realistic parameters: --ar 16:9 --v 6.1 --stylize 250 --chaos 5 --q 2. Output ONLY the raw prompt text without conversational preamble or markdown backticks.",
          prompt: "Analyze this image and generate the exact Midjourney v6.1 prompt that would recreate it."
        },
        flux: {
          system: "You are an expert prompt engineer for Black Forest Labs FLUX.1 [Dev / Pro]. Write a rich, natural language prompt describing this image in vivid detail: core subject, micro-textures (skin pores, fabric weave), authentic color grading, natural depth of field, and camera physics (e.g. shot on 50mm f/1.4 lens, natural ambient daylight). Do not include negative prompts or quality buzzwords like 'masterpiece'. Output ONLY the raw prompt.",
          prompt: "Analyze this image and generate the exact FLUX.1 prompt that would recreate it with high photorealism."
        },
        gpt_image: {
          system: "You are an expert AI prompt engineer for ChatGPT and GPT-4o Image. Analyze the image and craft a comprehensive, vivid, narrative-style descriptive prompt detailing character features, spatial layout, attire, architectural backdrop, color palette, lighting atmosphere, and style. Output ONLY the raw prompt.",
          prompt: "Analyze this image and generate the exact ChatGPT / GPT-4o image prompt that would recreate it."
        },
        gemini: {
          system: "You are an expert Google Gemini vision prompt engineer. Analyze the image and generate a complete, high-fidelity prompt capturing lighting physics, depth of field, character design, materials, and overall mood. Output ONLY the raw prompt.",
          prompt: "Analyze this image and produce a detailed prompt that accurately describes and reproduces it in Gemini."
        },
        imagen: {
          system: "You are an expert prompt engineer for Google Imagen 3. Deconstruct the image into lighting, textures, spatial depth, camera specifications, and stylistic hallmarks. Output ONLY the raw prompt.",
          prompt: "Analyze this image and generate the ideal Google Imagen 3 prompt to reconstruct it."
        },
        stable_diffusion: {
          system: "You are a Stable Diffusion (SD 1.5 / 2.1) master prompt engineer. Generate comma-separated weighted tags and tokens ((masterpiece, best quality:1.2)), detailed subject descriptors, lighting, octane render style, followed by a 'Negative prompt:' block. Output ONLY the prompt.",
          prompt: "Analyze this image and generate a Stable Diffusion prompt with weighted token tags and negative prompt."
        },
        sdxl: {
          system: "You are an SDXL (Stable Diffusion XL) prompt architect. Write a cinematic prompt with 35mm lens framing, global volumetric illumination, 8k resolution details, followed by standard SDXL negative tokens. Output ONLY the prompt.",
          prompt: "Analyze this image and output an SDXL prompt with negative prompt block."
        },
        leonardo_ai: {
          system: "You are a Leonardo AI prompt specialist using PhotoReal and Alchemy pipelines. Describe the image with dramatic chiaroscuro rim lighting, cinematic 8k resolution, micro-surface details, and Alchemy guidance. Output ONLY the prompt.",
          prompt: "Analyze this image and output the optimal Leonardo AI prompt."
        },
        kandinsky: {
          system: "You are a Kandinsky 3 prompt specialist. Focus on artistic contrast, deep rich saturation, painterly realism, atmospheric color balance, and volumetric lighting. Output ONLY the prompt.",
          prompt: "Analyze this image and output an expressive Kandinsky 3 prompt."
        },
        playground_ai: {
          system: "You are a Playground AI prompt specialist. Emphasize soft studio rim lighting, dreamy harmonious colors, aesthetic portrait composition, and clean render quality. Output ONLY the prompt.",
          prompt: "Analyze this image and output a Playground AI prompt."
        },
        ideogram: {
          system: "You are an Ideogram v2 prompt designer. Highlight exact typography in double quotes, graphic layout, vector geometry, poster composition, and clean visual branding. Output ONLY the prompt.",
          prompt: "Analyze this image and output an Ideogram v2 prompt including quotes for any text."
        },
        adobe_firefly: {
          system: "You are an Adobe Firefly 3 prompt specialist. Focus on commercial studio lighting, macro lens sharpness, photorealistic stock styling, and natural color temperature. Output ONLY the prompt.",
          prompt: "Analyze this image and output an Adobe Firefly 3 prompt."
        },
        recraft: {
          system: "You are a Recraft v3 prompt engineer. Describe the artwork in clean vector illustration terms, 3D icon modeling, brand iconography, sharp flat contours, and modern editorial styling. Output ONLY the prompt.",
          prompt: "Analyze this image and output a Recraft v3 design prompt."
        },
        dalle: {
          system: "You are an expert DALL-E 3 prompt engineer. Craft an expansive narrative scene description detailing lighting reflections, subject stance, color harmony, and cinematic wide composition. Output ONLY the prompt.",
          prompt: "Analyze this image and output the ideal DALL-E 3 prompt."
        }
      };

      const matchedConfig = MODEL_INSTRUCTIONS[targetFormat] || MODEL_INSTRUCTIONS.gemini;

      const geminiPayload = {
        contents: [
          {
            role: "user",
            parts: [
              { text: matchedConfig.prompt },
              {
                inline_data: {
                  mime_type: mimeType,
                  data: imageBase64
                }
              }
            ]
          }
        ],
        system_instruction: {
          parts: [{ text: matchedConfig.system }]
        },
        generationConfig: {
          temperature: 0.3,
          topK: 32,
          topP: 0.9,
          maxOutputTokens: 1024
        }
      };

      // 8. Helper to execute a model generation attempt against Gemini REST API
      async function attemptModel(modelName, key, keyIndex, userTierLabel) {
        const url = `${GEMINI_BASE_URL}/${modelName}:generateContent?key=${key}`;
        try {
          const response = await fetch(url, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(geminiPayload)
          });

          if (response.status === 429) {
            console.warn(`[Gemini Proxy] [${userTierLabel}] Model '${modelName}' hit HTTP 429 Quota/Rate Limit on key index ${keyIndex}.`);
            return {
              success: false,
              isQuotaOrNotFound: true,
              status: 429,
              reason: "HTTP 429 Quota Exceeded",
              model: modelName,
              keyIndex
            };
          }

          if (response.status === 404) {
            console.error(`[Gemini Proxy] [${userTierLabel}] Model '${modelName}' FAILED with HTTP 404 Not Found on key index ${keyIndex}.`);
            return {
              success: false,
              isQuotaOrNotFound: true,
              status: 404,
              reason: `HTTP 404 Model '${modelName}' Not Found`,
              model: modelName,
              keyIndex
            };
          }

          const data = await response.json();

          if (!response.ok) {
            const errMsg = (data.error?.message || "").toLowerCase();
            const isQuota = errMsg.includes("quota") || errMsg.includes("rate limit") || errMsg.includes("resource_exhausted");
            const isNotFound = errMsg.includes("not found") || errMsg.includes("not supported") || errMsg.includes("is not found") || errMsg.includes("invalid model");

            console.error(`[Gemini Proxy] [${userTierLabel}] Model '${modelName}' error on key index ${keyIndex} (HTTP ${response.status}):`, data.error?.message || JSON.stringify(data));

            return {
              success: false,
              isQuotaOrNotFound: isQuota || isNotFound,
              status: response.status,
              reason: data.error?.message || "HTTP Error",
              model: modelName,
              keyIndex
            };
          }

          const candidates = data.candidates || [];
          if (candidates.length > 0 && candidates[0].content?.parts?.length > 0) {
            const text = candidates[0].content.parts.map(p => p.text || "").join("").trim();
            if (text.length > 0) {
              console.log(`[Gemini Proxy] [${userTierLabel}] SUCCESS: Model '${modelName}' succeeded on key index ${keyIndex}.`);
              return {
                success: true,
                text,
                model: modelName,
                keyIndex,
                status: 200
              };
            }
          }

          return {
            success: false,
            isQuotaOrNotFound: false,
            status: 200,
            reason: "Empty candidate parts",
            model: modelName,
            keyIndex
          };

        } catch (fetchErr) {
          console.error(`[Gemini Proxy] [${userTierLabel}] Network error with model '${modelName}' on key index ${keyIndex}:`, fetchErr.message);
          return {
            success: false,
            isQuotaOrNotFound: false,
            status: "network_error",
            reason: fetchErr.message,
            model: modelName,
            keyIndex
          };
        }
      }

      // 9. Execute Model + Key Rotation based on User Tier
      let generatedText = "";
      let successfulModel = "";
      let successfulKeyIndex = -1;
      const executionLogs = [];

      if (isVip) {
        console.log(`[Gemini Proxy] Processing VIP request for UID ${authResult.uid} across ${apiKeys.length} keys in pool.`);
        vipKeyLoop: for (let k = 0; k < apiKeys.length; k++) {
          const currentKey = apiKeys[k];

          console.log(`[Gemini Proxy] VIP: Trying TIER_A '${TIER_A_MODEL}' on key index ${k}...`);
          const resA = await attemptModel(TIER_A_MODEL, currentKey, k, "VIP");
          executionLogs.push(resA);

          if (resA.success) {
            generatedText = resA.text;
            successfulModel = resA.model;
            successfulKeyIndex = resA.keyIndex;
            break vipKeyLoop;
          }

          console.warn(`[Gemini Proxy] VIP: TIER_A failed on key index ${k} (${resA.reason}). Falling back to TIER_B '${TIER_B_MODEL}' on key index ${k}...`);
          const resB = await attemptModel(TIER_B_MODEL, currentKey, k, "VIP");
          executionLogs.push(resB);

          if (resB.success) {
            generatedText = resB.text;
            successfulModel = resB.model;
            successfulKeyIndex = resB.keyIndex;
            break vipKeyLoop;
          }

          console.warn(`[Gemini Proxy] VIP: TIER_B also failed on key index ${k} (${resB.reason}). Moving to key index ${k + 1}...`);
        }
      } else {
        console.log(`[Gemini Proxy] Processing FREE request for UID ${authResult.uid} across ${apiKeys.length} keys in pool (TIER_B only).`);
        freeKeyLoop: for (let k = 0; k < apiKeys.length; k++) {
          const currentKey = apiKeys[k];
          console.log(`[Gemini Proxy] FREE: Trying TIER_B '${TIER_B_MODEL}' on key index ${k}...`);
          const resB = await attemptModel(TIER_B_MODEL, currentKey, k, "FREE");
          executionLogs.push(resB);

          if (resB.success) {
            generatedText = resB.text;
            successfulModel = resB.model;
            successfulKeyIndex = resB.keyIndex;
            break freeKeyLoop;
          }

          console.warn(`[Gemini Proxy] FREE: TIER_B failed on key index ${k} (${resB.reason}). Moving to key index ${k + 1}...`);
        }
      }

      if (!generatedText) {
        console.error(`[Gemini Proxy] All keys and models exhausted for ${isVip ? "VIP" : "FREE"} user. Trace:`, JSON.stringify(executionLogs));
        return new Response(
          JSON.stringify({
            error: "Server busy, please try again later.",
            status: 503,
            exhausted: true,
            userTier: isVip ? "vip" : "free",
            keysChecked: apiKeys.length
          }),
          { status: 503, headers: { ...corsHeaders, "Content-Type": "application/json" } }
        );
      }

      // 10. Clean up markdown fences
      let cleanPrompt = generatedText
        .replace(/^```[a-zA-Z]*\n?/, "")
        .replace(/\n?```$/, "")
        .trim();
      if (cleanPrompt.startsWith('"') && cleanPrompt.endsWith('"') && cleanPrompt.length > 2) {
        cleanPrompt = cleanPrompt.substring(1, cleanPrompt.length - 1).trim();
      }

      const isMidjourney = targetFormat.includes("midjourney");

      // 11. Return formatted JSON response
      return new Response(
        JSON.stringify({
          success: true,
          prompt: cleanPrompt,
          targetFormat: isMidjourney ? "midjourney" : (targetFormat || "gemini_chatgpt"),
          model: successfulModel,
          keyIndex: successfulKeyIndex,
          userTier: isVip ? "vip" : "free",
          detectedElements: isMidjourney
            ? ["Midjourney v6.1 Parameters", "Art Medium Synthesis", "Atmospheric Lighting", "Stylize Parameters"]
            : ["Lighting Physics", "Depth of Field", "Character Design"]
        }),
        { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } }
      );

    } catch (err) {
      console.error("[Gemini Proxy] Critical Unhandled Error:", err.stack || err.message);
      return new Response(
        JSON.stringify({ error: "Internal server error", details: err.message }),
        { status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" } }
      );
    }
  }
};
