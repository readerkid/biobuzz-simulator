// Freebuff Sites worker for the static BIOBUZZ simulator.
// Serves static assets and handles HTTP Range requests, which CheerpJ needs
// when it reads the simulator JARs.

const MIME = {
  '.js': 'text/javascript; charset=utf-8',
  '.mjs': 'text/javascript; charset=utf-8',
  '.html': 'text/html; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.wasm': 'application/wasm',
  '.jar': 'application/java-archive',
  '.glb': 'model/gltf-binary',
  '.gltf': 'model/gltf+json',
  '.java': 'text/plain; charset=utf-8',
  '.tsv': 'text/plain; charset=utf-8',
  '.txt': 'text/plain; charset=utf-8',
  '.md': 'text/plain; charset=utf-8',
  '.png': 'image/png',
};

function extension(pathname) {
  const name = pathname.slice(pathname.lastIndexOf('/') + 1);
  const dot = name.lastIndexOf('.');
  return dot >= 0 ? name.slice(dot).toLowerCase() : '';
}

function headersFor(asset, pathname) {
  const headers = new Headers(asset.headers);
  const type = MIME[extension(pathname)];
  if (type) headers.set('Content-Type', type);
  headers.set('Accept-Ranges', 'bytes');
  // Simulator JARs live in a version-named folder, so a day of caching is safe.
  if (/^\/(sim|vendor|assets)\//.test(pathname)) {
    headers.set('Cache-Control', 'public, max-age=86400');
  }
  return headers;
}

function parseRange(header, size) {
  const match = /^bytes=(\d*)-(\d*)$/.exec(header.trim());
  if (!match || (match[1] === '' && match[2] === '')) return null;
  let start;
  let end;
  if (match[1] === '') {
    const suffix = Number(match[2]);
    if (!Number.isFinite(suffix) || suffix <= 0) return { unsatisfiable: true };
    start = Math.max(0, size - suffix);
    end = size - 1;
  } else {
    start = Number(match[1]);
    end = match[2] === '' ? size - 1 : Math.min(Number(match[2]), size - 1);
  }
  if (!Number.isInteger(start) || !Number.isInteger(end) || start < 0 || start > end || start >= size) {
    return { unsatisfiable: true };
  }
  return { start, end };
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const rangeHeader = request.headers.get('Range');
    if ((request.method !== 'GET' && request.method !== 'HEAD') || !rangeHeader || rangeHeader.includes(',')) {
      const asset = await env.ASSETS.fetch(request);
      const headers = headersFor(asset, url.pathname);
      return new Response(asset.body, {
        status: asset.status,
        statusText: asset.statusText,
        headers,
      });
    }
    const asset = await env.ASSETS.fetch(new Request(url.toString(), { method: 'GET' }));
    const headers = headersFor(asset, url.pathname);
    if (asset.status !== 200) {
      return new Response(asset.body, {
        status: asset.status,
        statusText: asset.statusText,
        headers,
      });
    }
    const buffer = await asset.arrayBuffer();
    const size = buffer.byteLength;
    const range = parseRange(rangeHeader, size);
    if (!range || range.unsatisfiable) {
      headers.set('Content-Range', `bytes */${size}`);
      headers.set('Content-Length', '0');
      return new Response(null, { status: 416, statusText: 'Range Not Satisfiable', headers });
    }
    const body = buffer.slice(range.start, range.end + 1);
    headers.set('Content-Range', `bytes ${range.start}-${range.end}/${size}`);
    headers.set('Content-Length', String(body.byteLength));
    headers.delete('Content-Encoding');
    return new Response(request.method === 'HEAD' ? null : body, {
      status: 206,
      statusText: 'Partial Content',
      headers,
    });
  },
};
