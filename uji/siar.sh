# menaruh hasil sementara ke cabang salin-rupa-hasil tiap 45 detik supaya jalannya uji bisa diikuti
while sleep 45; do
  [ -d hasil ] || continue
  rm -rf /tmp/siar && cp -r hasil /tmp/siar 2>/dev/null
  cd /tmp/siar && git init -q -b salin-rupa-hasil && git config user.name "github-actions[bot]" && git config user.email "41898282+github-actions[bot]@users.noreply.github.com" && git add -A && git commit -q -m "Sementara ${GITHUB_SHA::7}" && git push -q -f "https://x-access-token:${TOKEN}@github.com/${GITHUB_REPOSITORY}.git" salin-rupa-hasil
  cd "$GITHUB_WORKSPACE"
done
