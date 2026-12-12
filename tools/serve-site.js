// Serves ../site (or the folder given as first argument) on http://localhost:3125 (or $PORT). No dependency.
const http = require("http");
const fs = require("fs");
const path = require("path");

const root = process.argv[2] ? path.resolve(process.argv[2]) : path.resolve(__dirname, "..", "site");
const port = Number(process.env.PORT) || 3125;
const types = {
  ".html": "text/html; charset=utf-8", ".css": "text/css; charset=utf-8", ".svg": "image/svg+xml",
  ".jpg": "image/jpeg", ".js": "text/javascript; charset=utf-8", ".png": "image/png", ".ttf": "font/ttf", ".txt": "text/plain; charset=utf-8",
};

http.createServer((req, res) => {
  let p = decodeURIComponent(new URL(req.url, "http://x").pathname);
  if (p.endsWith("/")) p += "index.html";
  const file = path.join(root, p);
  if (!file.startsWith(root + path.sep)) { res.writeHead(403).end(); return; }
  fs.readFile(file, (err, data) => {
    if (err) {
      res.writeHead(404, { "Content-Type": types[".html"] });
      fs.readFile(path.join(root, "404.html"), (e, page) => res.end(e ? "Not found" : page));
      return;
    }
    res.writeHead(200, { "Content-Type": types[path.extname(file)] || "application/octet-stream", "Cache-Control": "no-store" });
    res.end(data);
  });
}).listen(port, () => console.log(`Serein : http://localhost:${port} -> ${root}`));
