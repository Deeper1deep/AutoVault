#!/usr/bin/env bash
set -euo pipefail

# Reject tracked signing stores and private-key files.
mapfile -d '' tracked_files < <(git ls-files -z)
for file in "${tracked_files[@]}"; do
  lower="${file,,}"
  case "$lower" in
    *.jks|*.keystore|*.p12|*.pfx|*.pem|*.key|*upload-key*|*release-key*)
      echo "::error file=$file::Signing or private-key material must never be committed."
      exit 1
      ;;
  esac
done

# High-confidence token/private-key patterns and obvious hard-coded credentials.
if git grep -nI -E \
  '-----BEGIN (RSA |EC |OPENSSH |)PRIVATE KEY-----|gh[pousr]_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{30,}|AKIA[0-9A-Z]{16}|AIza[0-9A-Za-z_-]{30,}|(api[_-]?key|access[_-]?token|client[_-]?secret|password)[[:space:]]*[:=][[:space:]]*["\x27][^"\x27[:space:]]{12,}["\x27]' \
  -- . ':!*.md' ':!*.lock'; then
  echo "::error::Potential committed credential detected. Review the match and remove any real secret."
  exit 1
fi

echo "Secret/keystore scan passed."
