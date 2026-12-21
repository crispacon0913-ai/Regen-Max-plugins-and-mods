#!/bin/sh
# Arma index.html (página de un solo archivo) a partir de src/
cd "$(dirname "$0")/src" && { cat shell.html; echo "<script>"; cat core.js; echo "</script>"; echo "<script>"; cat res.js; echo "</script>"; echo "<script>"; cat ui.js; echo "</script>"; echo "</body></html>"; } > ../index.html
