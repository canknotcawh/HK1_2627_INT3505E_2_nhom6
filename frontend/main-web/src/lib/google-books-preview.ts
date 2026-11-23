import type { GoogleBooksApi } from "./google-identity";

const GOOGLE_BOOKS_SCRIPT = "https://www.google.com/books/jsapi.js";
let googleBooksApiPromise: Promise<GoogleBooksApi> | undefined;

export function loadGoogleBooksApi(): Promise<GoogleBooksApi> {
  const readyBooks = window.google?.books;
  if (readyBooks && readyBooks.DefaultViewer) return Promise.resolve(readyBooks);
  if (googleBooksApiPromise) return googleBooksApiPromise;

  googleBooksApiPromise = new Promise<GoogleBooksApi>((resolve, reject) => {
    const initialize = () => {
      const books = window.google?.books;
      if (!books) {
        reject(new Error("Google Books API did not initialize."));
        return;
      }

      if (books.DefaultViewer) {
        resolve(books);
        return;
      }

      try {
        books.load({ language: "vi" });
        let settled = false;
        let intervalId: number | undefined;
        let timeoutId: number | undefined;
        const checkReady = () => {
          const ready = window.google?.books;
          if (!ready?.DefaultViewer || settled) return;
          settled = true;
          if (intervalId !== undefined) window.clearInterval(intervalId);
          if (timeoutId !== undefined) window.clearTimeout(timeoutId);
          resolve(ready);
        };

        books.setOnLoadCallback(checkReady);
        if (!settled) intervalId = window.setInterval(checkReady, 100);
        if (!settled) timeoutId = window.setTimeout(() => {
          window.clearInterval(intervalId);
          reject(new Error("Google Books viewer did not become ready."));
        }, 15000);
        checkReady();
      } catch (error) {
        reject(error);
      }
    };

    if (readyBooks?.load) {
      initialize();
    } else {
      let script = document.querySelector<HTMLScriptElement>(`script[src="${GOOGLE_BOOKS_SCRIPT}"]`);
      if (!script) {
        script = document.createElement("script");
        script.src = GOOGLE_BOOKS_SCRIPT;
        script.async = true;
        script.onerror = () => {
          script?.remove();
          reject(new Error("Could not load Google Books API."));
        };
        script.addEventListener("load", initialize, { once: true });
        document.head.appendChild(script);
      } else {
        script.addEventListener("load", initialize, { once: true });
      }
    }
  }).catch((error: unknown) => {
    googleBooksApiPromise = undefined;
    throw error;
  });

  return googleBooksApiPromise!;
}

export function previewCandidates(ggId: string | null, isbn13?: string | null): string[] {
  const candidates: string[] = [];
  if (ggId) candidates.push(ggId);
  if (isbn13) candidates.push(`ISBN:${isbn13}`);
  return candidates;
}

export function tryLoadViewer(books: GoogleBooksApi, container: HTMLElement, identifiers: string[]): Promise<boolean> {
  return new Promise<boolean>((resolve) => {
    try {
      const viewer = new books.DefaultViewer(container);
      viewer.load(identifiers, () => resolve(false), () => resolve(true));
    } catch {
      resolve(false);
    }
  });
}

const previewProbeCache = new Map<string, Promise<boolean>>();

/** Quietly checks whether Google Books can embed a preview, so the button can say so up front. */
export function probePreviewAvailable(ggId: string | null, isbn13?: string | null): Promise<boolean> {
  const candidates = previewCandidates(ggId, isbn13);
  if (candidates.length === 0) return Promise.resolve(false);
  const key = candidates.join("|");
  const cached = previewProbeCache.get(key);
  if (cached) return cached;

  const probe = loadGoogleBooksApi()
    .then(async (books) => {
      const holder = document.createElement("div");
      holder.setAttribute("aria-hidden", "true");
      holder.style.cssText = "position:fixed;left:-9999px;top:0;width:320px;height:240px;overflow:hidden";
      document.body.appendChild(holder);
      try {
        return await tryLoadViewer(books, holder, candidates);
      } finally {
        holder.remove();
      }
    })
    .catch(() => {
      previewProbeCache.delete(key);
      return true;
    });
  previewProbeCache.set(key, probe);
  return probe;
}
