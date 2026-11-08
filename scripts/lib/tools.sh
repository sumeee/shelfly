#!/usr/bin/env bash
# Fetch the two linters that are not Gradle plugins.
#
# Both live in the repository root and are gitignored, so a fresh clone has neither and a working tree never carries a binary.
# Nothing is installed system-wide: no package manager, no sudo, no PATH changes.
#
# Neither is pinned.
# Tracking the latest release means a rule the upstream tool adds is caught the next time anyone runs it, rather than whenever someone remembers to bump a version - and a pin in CI that drifts from what everyone runs locally is worse than no pin at all.
#
# This is sourced rather than executed, and CI calls the same scripts that source it, so the download happens in exactly one place for both.
#
#   source "$(dirname "${BASH_SOURCE[0]}")/lib/tools.sh"
#   ensure_ktlint
#   ensure_editorconfig_checker

# On Windows (Git Bash, MSYS2, Cygwin) the downloaded tools are .exe files, and the scripts call them through these variables rather than by a hard-coded name.
case "$(uname -s)" in
  MINGW* | MSYS* | CYGWIN*) EXE_SUFFIX=.exe ;;
  *) EXE_SUFFIX= ;;
esac
EC_BIN="./editorconfig-checker${EXE_SUFFIX}"
SHELLCHECK_BIN="./shellcheck${EXE_SUFFIX}"

# editorconfig-checker publishes per-platform tarballs, so the asset name has to be built rather than guessed.
ec_asset() {
  local os arch
  case "$(uname -s)" in
    Linux) os=linux ;;
    Darwin)
      printf 'editorconfig-checker-darwin-all'
      return 0
      ;;
    MINGW* | MSYS* | CYGWIN*) os=windows ;;
    *)
      echo "error: unsupported OS $(uname -s) for editorconfig-checker" >&2
      return 1
      ;;
  esac
  case "$(uname -m)" in
    x86_64 | amd64) arch=amd64 ;;
    aarch64 | arm64) arch=arm64 ;;
    *)
      echo "error: unsupported architecture $(uname -m) for editorconfig-checker" >&2
      return 1
      ;;
  esac
  printf 'editorconfig-checker-%s-%s' "$os" "$arch"
}

ensure_editorconfig_checker() {
  [ -x "$EC_BIN" ] && return 0

  local asset
  asset="$(ec_asset)" || return 1

  echo "editorconfig-checker not present, fetching the latest release..." >&2
  # -O so a partial download cannot be left behind as an executable that fails in a confusing way later.
  # Starting with v4.0.0, the archive contains 'editorconfig-checker' at top level rather than 'bin/${asset}'.
  if ! curl -sSLf "https://github.com/editorconfig-checker/editorconfig-checker/releases/latest/download/${asset}.tar.gz" \
    | tar xz -O "editorconfig-checker${EXE_SUFFIX}" > editorconfig-checker.tmp; then
    rm -f editorconfig-checker.tmp
    echo "error: could not download editorconfig-checker." >&2
    return 1
  fi
  chmod a+x editorconfig-checker.tmp
  mv editorconfig-checker.tmp "$EC_BIN"
  echo "editorconfig-checker $("$EC_BIN" --version) ready" >&2
}

ensure_shellcheck() {
  [ -x "$SHELLCHECK_BIN" ] && return 0

  echo "shellcheck not present, fetching the latest release..." >&2
  if [ -n "$EXE_SUFFIX" ]; then
    # The Windows build is a zip holding shellcheck.exe at the top level, and only an x86_64 one is published.
    if ! command -v unzip >/dev/null 2>&1; then
      echo "error: unzip not found, it is needed to unpack shellcheck." >&2
      return 1
    fi
    if ! curl -sSLf -o shellcheck.zip.tmp "https://github.com/koalaman/shellcheck/releases/download/stable/shellcheck-stable.zip"       || ! unzip -p shellcheck.zip.tmp shellcheck.exe > shellcheck.tmp; then
      rm -f shellcheck.zip.tmp shellcheck.tmp
      echo "error: could not download shellcheck." >&2
      return 1
    fi
    rm -f shellcheck.zip.tmp
  else
    local arch
    case "$(uname -m)" in
      x86_64 | amd64) arch=x86_64 ;;
      aarch64 | arm64) arch=aarch64 ;;
      *)
        echo "error: unsupported architecture $(uname -m) for shellcheck" >&2
        return 1
        ;;
    esac
    # The tarball holds shellcheck-<version>/shellcheck, and the version is in the path, so extract by suffix rather than by full name.
    if ! curl -sSLf "https://github.com/koalaman/shellcheck/releases/download/stable/shellcheck-stable.linux.${arch}.tar.xz"       | tar xJ --wildcards -O '*/shellcheck' > shellcheck.tmp; then
      rm -f shellcheck.tmp
      echo "error: could not download shellcheck." >&2
      return 1
    fi
  fi
  chmod a+x shellcheck.tmp
  mv shellcheck.tmp "$SHELLCHECK_BIN"
  echo "shellcheck ready" >&2
}

ensure_ktlint() {
  [ -x ./ktlint ] && return 0

  echo "ktlint not present, fetching the latest release..." >&2
  if ! curl -sSLf -o ktlint.tmp https://github.com/pinterest/ktlint/releases/latest/download/ktlint; then
    rm -f ktlint.tmp
    echo "error: could not download ktlint." >&2
    return 1
  fi
  chmod a+x ktlint.tmp
  mv ktlint.tmp ktlint
  echo "ktlint ready" >&2
}
