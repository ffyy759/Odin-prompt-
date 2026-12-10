/**
 * Odin Prompt ImageKit Upload & Delete Proxy - Cloudflare Worker
 * 
 * Free Tier: 100,000 requests/day, 0 risk of charges, no credit card required.
 * Proxies image uploads and deletions to ImageKit.io REST API securely using a secret private key.
 * 
 * Security:
 * - Requires Authorization: Bearer <idToken>
 * - Verifies token with Google Identity Toolkit
 * - Queries Firestore /users/{uid} to confirm role == 'admin'
 * - Blocks any unauthorized or non-admin callers (401/403)
 */

const IMAGEKIT_PUBLIC_KEY = "public_ft+XctRWutm7sS3e1qylDnT3QqY=";
const IMAGEKIT_UPLOAD_ENDPOINT = "https://upload.imagekit.io/api/v1/files/upload";
const FIREBASE_API_KEY_FALLBACK = "AIzaSyAazD1biot1SGr6xuSurb5tQH7N5jC_D38";
const FIREBASE_PROJECT_ID_FALLBACK = "turbo-b5df0";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "POST, GET, DELETE, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Authorization",
};

/**
 * Verifies that the caller provided a valid Firebase ID token and has role == 'admin' in Firestore.
 */
async function verifyAdminAuth(request, env) {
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
  const projectId = env.FIREBASE_PROJECT_ID || FIREBASE_PROJECT_ID_FALLBACK;

  // 1. Verify token with Google Identity Toolkit
  let uid = null;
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
    uid = data.users?.[0]?.localId;
    if (!uid) {
      return {
        authorized: false,
        status: 401,
        error: "Unauthorized: Could not determine user ID from token."
      };
    }
  } catch (err) {
    return {
      authorized: false,
      status: 500,
      error: `Internal error during token verification: ${err.message}`
    };
  }

  // 2. Query Firestore /users/{uid} to confirm role == "admin"
  try {
    const firestoreUrl = `https://firestore.googleapis.com/v1/projects/${projectId}/databases/(default)/documents/users/${uid}`;
    const firestoreRes = await fetch(firestoreUrl, {
      method: "GET",
      headers: {
        "Authorization": `Bearer ${idToken}`
      }
    });

    if (firestoreRes.status === 404) {
      return {
        authorized: false,
        status: 403,
        error: "Forbidden: User profile not found in database."
      };
    }

    if (!firestoreRes.ok) {
      return {
        authorized: false,
        status: 403,
        error: `Forbidden: Database check failed (${firestoreRes.status}).`
      };
    }

    const doc = await firestoreRes.json();
    const role = doc.fields?.role?.stringValue;

    if (!role || role.toLowerCase() !== "admin") {
      return {
        authorized: false,
        status: 403,
        error: "Forbidden: Administrator role required to perform ImageKit operations."
      };
    }

    return { authorized: true, uid, role };
  } catch (err) {
    return {
      authorized: false,
      status: 500,
      error: `Internal error checking administrator role: ${err.message}`
    };
  }
}

/**
 * Searches ImageKit for a fileId matching the provided URL or filename.
 */
async function findImageKitFileId(fileUrl, basicAuth) {
  if (!fileUrl) return null;

  try {
    // Extract base filename without query parameters or hash
    const parts = fileUrl.split("/").pop();
    const cleanName = parts ? parts.split("?")[0].split("#")[0].trim() : "";
    if (!cleanName) return null;

    // Search attempt 1: by exact name
    let searchUrl = `https://api.imagekit.io/v1/files?name=${encodeURIComponent(cleanName)}`;
    let searchRes = await fetch(searchUrl, {
      headers: { "Authorization": `Basic ${basicAuth}` }
    });

    if (searchRes.ok) {
      const searchData = await searchRes.json();
      if (Array.isArray(searchData) && searchData.length > 0) {
        // Find best match or fallback to first result
        const match = searchData.find(f => f.name === cleanName || f.url === fileUrl || fileUrl.includes(f.filePath));
        return match ? match.fileId : searchData[0].fileId;
      }
    }

    // Search attempt 2: by searchQuery
    const queryUrl = `https://api.imagekit.io/v1/files?searchQuery=${encodeURIComponent('name="' + cleanName + '"')}`;
    searchRes = await fetch(queryUrl, {
      headers: { "Authorization": `Basic ${basicAuth}` }
    });

    if (searchRes.ok) {
      const searchData = await searchRes.json();
      if (Array.isArray(searchData) && searchData.length > 0) {
        return searchData[0].fileId;
      }
    }

    // Search attempt 3: search within /prompts folder
    const folderUrl = `https://api.imagekit.io/v1/files?path=%2Fprompts&limit=100`;
    searchRes = await fetch(folderUrl, {
      headers: { "Authorization": `Basic ${basicAuth}` }
    });

    if (searchRes.ok) {
      const searchData = await searchRes.json();
      if (Array.isArray(searchData)) {
        const match = searchData.find(f => f.name === cleanName || f.url === fileUrl || fileUrl.includes(f.filePath) || fileUrl.includes(f.name));
        if (match) return match.fileId;
      }
    }
  } catch (err) {
    console.warn("Could not find fileId from ImageKit API:", err.message);
  }

  return null;
}

export default {
  async fetch(request, env, ctx) {
    // 1. Handle CORS preflight
    if (request.method === "OPTIONS") {
      return new Response(null, { headers: corsHeaders, status: 204 });
    }

    // 2. Health check / service info
    if (request.method === "GET") {
      return new Response(
        JSON.stringify({
          status: "online",
          service: "Odin Prompt ImageKit Proxy",
          imagekitEndpoint: "https://ik.imagekit.io/2hflzwteu",
          security: "Firebase Admin ID Token verification required",
          supportedActions: ["upload (POST)", "deleteImage (POST / DELETE)"]
        }),
        { headers: { ...corsHeaders, "Content-Type": "application/json" } }
      );
    }

    if (request.method !== "POST" && request.method !== "DELETE") {
      return new Response(
        JSON.stringify({ error: "Method not allowed. Send a POST or DELETE request." }),
        { status: 405, headers: { ...corsHeaders, "Content-Type": "application/json" } }
      );
    }

    // 3. Security: Verify Firebase ID Token and Admin Role
    const authResult = await verifyAdminAuth(request, env);
    if (!authResult.authorized) {
      return new Response(
        JSON.stringify({ error: authResult.error }),
        { status: authResult.status, headers: { ...corsHeaders, "Content-Type": "application/json" } }
      );
    }

    try {
      // 4. Verify Cloudflare Worker Secret
      const privateKey = env.IMAGEKIT_PRIVATE_KEY;
      if (!privateKey) {
        return new Response(
          JSON.stringify({
            error: "Missing IMAGEKIT_PRIVATE_KEY secret in Cloudflare Worker environment. Please run: wrangler secret put IMAGEKIT_PRIVATE_KEY"
          }),
          { status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" } }
        );
      }

      const basicAuth = btoa(`${privateKey}:`);

      // 5. Parse incoming JSON or multipart payload
      let body = {};
      const contentType = request.headers.get("content-type") || "";
      if (contentType.includes("application/json")) {
        try {
          body = await request.json();
        } catch (e) {
          body = {};
        }
      } else if (contentType.includes("multipart/form-data") || contentType.includes("application/x-www-form-urlencoded")) {
        const formData = await request.formData();
        for (const [key, val] of formData.entries()) {
          body[key] = val;
        }
      } else {
        try {
          body = await request.json();
        } catch (_) {}
      }

      // Check for DELETE action: by HTTP method DELETE or action: "deleteImage" / "delete"
      const url = new URL(request.url);
      const isDelete = request.method === "DELETE" ||
                       body.action === "deleteImage" ||
                       body.action === "delete" ||
                       body.action === "delete_image" ||
                       body.deleteImage === true ||
                       url.searchParams.get("action") === "deleteImage" ||
                       url.searchParams.get("action") === "delete";

      if (isDelete) {
        let fileId = body.fileId || url.searchParams.get("fileId");
        const fileUrl = body.url || body.fileUrl || body.imageUrl || url.searchParams.get("url");

        // If fileId not provided directly, lookup from ImageKit using the stored URL
        if (!fileId && fileUrl) {
          fileId = await findImageKitFileId(fileUrl, basicAuth);
        }

        if (!fileId) {
          return new Response(
            JSON.stringify({
              success: false,
              error: "Missing required 'fileId' or 'url' to identify ImageKit file for deletion.",
              details: { urlProvided: !!fileUrl, searched: true }
            }),
            { status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" } }
          );
        }

        // Call ImageKit REST Delete File API
        const ikDeleteResponse = await fetch(`https://api.imagekit.io/v1/files/${encodeURIComponent(fileId)}`, {
          method: "DELETE",
          headers: {
            "Authorization": `Basic ${basicAuth}`
          }
        });

        // 204 No Content or 200 OK means successfully deleted
        if (ikDeleteResponse.status === 204 || ikDeleteResponse.status === 200 || ikDeleteResponse.ok) {
          return new Response(
            JSON.stringify({
              success: true,
              message: `ImageKit file ${fileId} deleted successfully.`,
              fileId
            }),
            { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } }
          );
        } else if (ikDeleteResponse.status === 404) {
          // File was already removed or doesn't exist — treat as success so prompt deletion continues smoothly
          return new Response(
            JSON.stringify({
              success: true,
              message: `ImageKit file ${fileId} was already deleted or not found.`,
              fileId,
              alreadyDeleted: true
            }),
            { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } }
          );
        } else {
          const deleteErr = await ikDeleteResponse.text();
          return new Response(
            JSON.stringify({
              success: false,
              error: `ImageKit delete failed (${ikDeleteResponse.status}): ${deleteErr}`,
              status: ikDeleteResponse.status
            }),
            { status: ikDeleteResponse.status, headers: { ...corsHeaders, "Content-Type": "application/json" } }
          );
        }
      }

      // 6. Image Upload Flow
      let imageBase64 = body.imageBase64 || body.image || body.file || "";
      let fileName = body.fileName || `prompt_${Date.now()}.jpg`;

      if (!imageBase64) {
        return new Response(
          JSON.stringify({ error: "Missing required 'imageBase64' or 'file' field in request body." }),
          { status: 400, headers: { ...corsHeaders, "Content-Type": "application/json" } }
        );
      }

      // 7. Construct multipart FormData for ImageKit REST API
      const ikFormData = new FormData();
      ikFormData.append("file", imageBase64);
      ikFormData.append("fileName", fileName);
      ikFormData.append("folder", "/prompts");
      ikFormData.append("useUniqueFileName", "true");

      // 8. Call ImageKit REST upload endpoint
      const ikResponse = await fetch(IMAGEKIT_UPLOAD_ENDPOINT, {
        method: "POST",
        headers: {
          "Authorization": `Basic ${basicAuth}`,
        },
        body: ikFormData,
      });

      const ikData = await ikResponse.json();

      if (!ikResponse.ok) {
        return new Response(
          JSON.stringify({
            error: ikData.message || "ImageKit upload failed.",
            details: ikData
          }),
          { status: ikResponse.status, headers: { ...corsHeaders, "Content-Type": "application/json" } }
        );
      }

      // 9. Return public URL and fileId directly to Android app
      return new Response(
        JSON.stringify({
          success: true,
          url: ikData.url,
          fileId: ikData.fileId,
          name: ikData.name,
          thumbnailUrl: ikData.thumbnailUrl || ikData.url
        }),
        { status: 200, headers: { ...corsHeaders, "Content-Type": "application/json" } }
      );

    } catch (err) {
      return new Response(
        JSON.stringify({ error: err.message || "Internal Worker Error" }),
        { status: 500, headers: { ...corsHeaders, "Content-Type": "application/json" } }
      );
    }
  }
};
