#!/usr/bin/env bash
# Check that the release notes shown in the What's New screen were written for the version being shipped.
#
# CLAUDE.md treats release_notes.txt as part of "done" rather than a release-time chore, but nothing enforced that until now.
# Stale notes ship the previous version's list to users, which is silent - the app renders whatever the file says.
#
# Verifies:
#   - the file holds at least one note, so a version bump cannot ship an empty list.
#   - the file does not open with a "Shelfly <versionName>" heading, because the What's New screen and the GitHub Release already show the version above the notes.
#   - the English notes differ from the Fastlane changelog of the previous versionCode, which is how notes nobody rewrote after a version bump are recognised.
#   - every locale in androidResources.localeFilters has a release_notes-<locale>.txt beside the English file, with the same number of notes under the same headings.
#     The count is what catches a note added in English and never translated: the app would otherwise show that language the previous, shorter list without complaint.
#   - Fastlane and F-Droid changelogs exist under fastlane/metadata/android/<locale>/changelogs/<versionCode>.txt and stay within the 500-character limit.
#
#   scripts/check-release-notes.sh
#
# Exits non-zero with an explanation when any check fails.
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
versions_file="$root/gradle/libs.versions.toml"
notes_file="$root/app/src/main/assets/release_notes.txt"

for f in "$versions_file" "$notes_file"; do
  if [[ ! -f "$f" ]]; then
    echo "error: expected file not found: $f" >&2
    exit 1
  fi
done

# The catalog holds the single source of truth, as 'versionName = "4.0.6"' under [versions].
version="$(sed -n 's/^versionName[[:space:]]*=[[:space:]]*"\([^"]*\)".*/\1/p' "$versions_file" | head -n 1)"
if [[ -z "$version" ]]; then
  echo "error: could not read versionName from $versions_file" >&2
  exit 1
fi

code="$(sed -n 's/^versionCode[[:space:]]*=[[:space:]]*"\([^"]*\)".*/\1/p' "$versions_file" | head -n 1)"
if [[ -z "$code" ]]; then
  echo "error: could not read versionCode from $versions_file" >&2
  exit 1
fi

# Prints the lines of a notes file that carry text.
# Strips carriage returns so a file saved with CRLF endings does not fail for invisible reasons.
notes_in() {
  tr -d '\r' < "$1" | grep '[^[:space:]]' || true
}

# Prints the number of notes under each heading, as "5" for a plain list or "0 3 2" for one split into New and Fixes.
# A heading is any line that is not a bullet, and the first number counts the notes above the first heading.
layout_of() {
  notes_in "$1" | awk '/^•/ { count++; next } { printf "%d ", count; count = 0 } END { printf "%d", count }'
}

notes="$(notes_in "$notes_file")"
if [[ -z "$notes" ]]; then
  echo "error: app/src/main/assets/release_notes.txt has no notes for $version." >&2
  echo "Add one bullet per user-visible change, describing what is different in the app." >&2
  exit 1
fi
notes_layout="$(layout_of "$notes_file")"
notes_count="$(grep -c '^•' <<< "$notes" || true)"
if [[ "$notes_count" -eq 0 ]]; then
  echo "error: app/src/main/assets/release_notes.txt has no line starting with a bullet (•)." >&2
  exit 1
fi

# The previous release is the highest versionCode below the current one that has a changelog.
previous_code="$(
  find "$root/fastlane/metadata/android/en-US/changelogs" -name '*.txt' -exec basename {} .txt \; |
    awk -v current="$code" '/^[0-9]+$/ && $1 < current + 0 && $1 > max + 0 { max = $1 } END { print max }'
)"
if [[ -n "$previous_code" ]]; then
  previous_notes="$(notes_in "$root/fastlane/metadata/android/en-US/changelogs/$previous_code.txt")"
  if [[ "$notes" == "$previous_notes" ]]; then
    echo "error: app/src/main/assets/release_notes.txt still holds the notes of the previous release (code $previous_code)." >&2
    echo "Start a fresh list for $version (code $code)." >&2
    exit 1
  fi
fi

# Translations.
# Read across lines, as check-config.sh does: the list is one locale per line.
locales="$(awk '/localeFilters/,/^[[:space:]]*\)/' "$root/app/build.gradle.kts" | grep -oE '"[a-z]{2}"' | tr -d '"' | grep -vx en | sort -u)"
if [[ -z "$locales" ]]; then
  echo "error: could not read androidResources.localeFilters from app/build.gradle.kts" >&2
  exit 1
fi

failed=0
for file in "$notes_file" "${notes_file%.txt}"-*.txt; do
  if notes_in "$file" | head -n 1 | grep -qE '^Shelfly [0-9]'; then
    echo "error: app/src/main/assets/$(basename "$file") opens with a version heading, which the What's New screen already shows." >&2
    failed=1
  fi
done

for locale in $locales; do
  translated="$root/app/src/main/assets/release_notes-$locale.txt"
  if [[ ! -f "$translated" ]]; then
    echo "error: app/src/main/assets/release_notes-$locale.txt is missing." >&2
    failed=1
    continue
  fi
  translated_layout="$(layout_of "$translated")"
  if [[ "$translated_layout" != "$notes_layout" ]]; then
    echo "error: release_notes-$locale.txt is laid out differently from the English file (notes per heading: $translated_layout, English: $notes_layout)." >&2
    failed=1
  fi
done

declare -A fastlane_locales=(
  ["en"]="en-US"
  ["ar"]="ar"
  ["da"]="da-DK"
  ["de"]="de-DE"
  ["es"]="es-ES"
  ["fi"]="fi-FI"
  ["fr"]="fr-FR"
  ["it"]="it-IT"
  ["pl"]="pl-PL"
  ["pt"]="pt-BR"
  ["ro"]="ro"
  ["ru"]="ru-RU"
  ["tr"]="tr-TR"
  ["uk"]="uk"
  ["zh"]="zh-CN"
)

all_locales="en $locales"
for loc in $all_locales; do
  fl="${fastlane_locales[$loc]:-$loc}"
  cl_file="$root/fastlane/metadata/android/$fl/changelogs/$code.txt"
  if [[ ! -f "$cl_file" ]]; then
    echo "error: Fastlane changelog missing: fastlane/metadata/android/$fl/changelogs/$code.txt" >&2
    failed=1
    continue
  fi
  # wc -m counts characters only under a UTF-8 locale and silently counts bytes otherwise, which doubles every Cyrillic or Arabic letter.
  char_count="$(LC_ALL=C.UTF-8 wc -m < "$cl_file" | tr -d ' ')"
  if [[ "$char_count" -gt 500 ]]; then
    echo "error: fastlane/metadata/android/$fl/changelogs/$code.txt exceeds 500 characters ($char_count chars)." >&2
    failed=1
  fi
done

if [[ "$failed" -ne 0 ]]; then
  echo "" >&2
  echo "Every language shows its own release_notes-<locale>.txt in the What's New screen, so each one has to be updated alongside the English file." >&2
  echo "Run ./gradlew :app:exportFastlaneChangelogs to export them to fastlane changelogs." >&2
  exit 1
fi

echo "release notes and fastlane changelogs OK: $version (code $code, $notes_count note(s), $(wc -w <<< "$locales") translation(s))"
