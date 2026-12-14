export type PkcePair = {
  verifier: string
  challenge: string
}

function base64UrlEncode(bytes: Uint8Array): string {
  let binary = ""
  bytes.forEach((byte) => { binary += String.fromCharCode(byte) })
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "")
}

export async function createPkcePair(): Promise<PkcePair> {
  if (!globalThis.crypto?.getRandomValues || !globalThis.crypto.subtle) {
    throw new Error("This browser cannot securely start SSO. Use HTTPS or localhost.")
  }

  const random = crypto.getRandomValues(new Uint8Array(32))
  const verifier = base64UrlEncode(random)
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(verifier))
  return { verifier, challenge: base64UrlEncode(new Uint8Array(digest)) }
}
