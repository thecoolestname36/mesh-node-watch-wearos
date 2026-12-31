#!/usr/bin/env bash
# Builds a release of the app, checks and signs it, and (after a confirm) hands it to the testers on Google Play.
#
#   scripts/release.sh                      build, check, upload to the internal testing track (asks first)
#   scripts/release.sh --tag 0.2            make it release/v0.2, a tag at HEAD (v and release/ prefixes optional)
#   scripts/release.sh --push               push the branch and its release tag to origin before uploading. The repository is
#                                           public: search the whole history for private things before that, see AGENTS.md
#   scripts/release.sh --build-only         build, check and sign only (upload build/release/*.aab by hand)
#   scripts/release.sh --track wear:<name>  upload to another testing track (default: wear:qa, which is internal testing)
#   scripts/release.sh --map <file>         build in this map. Every tester gets it. Default: maps/sample.kmz, and never the one
#                                           that local.properties names
#   scripts/release.sh --notes "<text>"     what testers read about it (default: the commits since the last release)
#   scripts/release.sh --draft              upload as a draft, to be rolled out in Play Console
#   scripts/release.sh --yes                do not ask before uploading
#
# The store gets tags only: HEAD must be exactly a release/v* tag on GitHub's main, with nothing uncommitted.
# The tag is made and pushed only after the tests, the build and the checks, and after the question: a version is not used up by a
# release that did not work out.
# The whole release in one command, once the work is committed:
#   scripts/release.sh --tag 0.2 --push
#
# Once, before the first release:
#   1. Make the upload key. It only proves that an upload comes from us; Google holds the key that the watches check, and can
#      reset this one when it is lost:
#        keytool -genkeypair -keystore ~/mesh-node-upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
#   2. In Play Console, create the app. Under Test and release > Advanced settings > Form factors, add Wear OS and choose "Use a
#      dedicated release track for Wear OS". Upload the first build by hand to the internal testing track of Wear OS
#      (--tag 0.1 --build-only makes it): Google Play does not take the very first one from a script. Add the testers there.
#   3. In Google Cloud Console, enable the Google Play Android Developer API, and make a service account with a JSON key.
#      In Play Console, under Users and permissions, invite its address, for this app only, to "Release apps to testing tracks".
#
# Uploading needs, in your shell profile (never in the repo):
#   MESHNODE_UPLOAD_KEYSTORE  the file with the upload key
#   MESHNODE_UPLOAD_PASSWORD  its password
#   MESHNODE_PLAY_ACCOUNT     the JSON file of the service account
set -euo pipefail

PACKAGE="io.github.thecoolestname36.meshnode"
API="https://androidpublisher.googleapis.com"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT="$ROOT/build/release"

deploy=1 yes=0 push=0 status=completed
want_tag="" notes="" map="maps/sample.kmz" track="wear:qa"
while [ $# -gt 0 ]; do
  case "$1" in
    --build-only) deploy=0 ;;
    --tag) want_tag="${2:?--tag needs a version, e.g. 0.2}"; shift ;;
    --push) push=1 ;;
    --track) track="${2:?--track needs a name, e.g. wear:qa}"; shift ;;
    --map) map="${2:?--map needs a KMZ file}"; shift ;;
    --notes) notes="${2:?--notes needs a text}"; shift ;;
    --draft) status=draft ;;
    --yes) yes=1 ;;
    -h|--help) sed -n '2,/^set -euo/{/^set -euo/!p}' "$0"; exit 0 ;;
    *) echo "Unknown option: $1 (see --help)" >&2; exit 2 ;;
  esac
  shift
done

fail() { echo "FAIL: $*" >&2; exit 1; }
map="$(realpath -- "$map" 2> /dev/null)" && [ -f "$map" ] || fail "the map is missing"
cd "$ROOT"

# What cannot work is said now, not after the build.
case "$track" in
  wear:production) fail "this script is for testers; the step to everybody belongs into Play Console" ;;
  wear:?*) ;;
  *) fail "the track of a watch app starts with wear: (wear:qa is internal testing)" ;;
esac
for tool in curl jarsigner jq openssl unzip; do command -v "$tool" > /dev/null || fail "$tool not found"; done
keystore="${MESHNODE_UPLOAD_KEYSTORE:-}" account="${MESHNODE_PLAY_ACCOUNT:-}"
if [ "$deploy" -eq 1 ]; then
  [ -n "$keystore" ] || fail "MESHNODE_UPLOAD_KEYSTORE is not set (see --help)"
  [ -n "$account" ] || fail "MESHNODE_PLAY_ACCOUNT is not set (see --help)"
  jq -e '.client_email and .private_key' "$account" > /dev/null 2>&1 || fail "MESHNODE_PLAY_ACCOUNT is not the JSON file of a service account"
fi
if [ -n "$keystore" ]; then
  [ -f "$keystore" ] || fail "MESHNODE_UPLOAD_KEYSTORE names a file that does not exist"
  [ -n "${MESHNODE_UPLOAD_PASSWORD:-}" ] || fail "MESHNODE_UPLOAD_PASSWORD is not set"
fi

# Git state: what is being released.
head="$(git rev-parse HEAD)"
commit="$(git rev-parse --short HEAD)"
git_branch="$(git rev-parse --abbrev-ref HEAD)"
dirty=0
[ -z "$(git status --porcelain)" ] || dirty=1
tag="$(git tag --points-at HEAD --list 'release/v*')"

# --tag: a tag already at HEAD is left alone, so re-running after a failed upload is harmless; one pointing elsewhere is a
# mistake worth stopping for.
if [ -n "$want_tag" ]; then
  [ "$dirty" -eq 0 ] || fail "refusing to tag with uncommitted changes: the tag would not describe what is released"
  normalised="${want_tag#release/}"; normalised="${normalised#v}"
  [[ "$normalised" =~ ^[0-9]+\.[0-9]+(\.[0-9]+)?$ ]] || fail "a version looks like 0.2 or 0.2.1"
  want="release/v$normalised"
  existing="$(git rev-parse -q --verify "refs/tags/$want^{commit}" 2> /dev/null || true)"
  [ -z "$existing" ] || [ "$existing" = "$head" ] || fail "$want already exists at $(git rev-parse --short "$existing"), not HEAD ($commit)"
  [ -z "$tag" ] || [ "$tag" = "$want" ] || fail "HEAD ($commit) already has another release tag: ${tag//$'\n'/, }"
  tag="$want"
fi
[[ "$tag" != *$'\n'* ]] || fail "HEAD ($commit) has more than one release tag: ${tag//$'\n'/, }"

# The commit that the tag names on GitHub, or nothing. For an annotated tag that is the second line, the one with ^{}.
public_tag() { git ls-remote origin "refs/tags/$tag" "refs/tags/$tag^{}" | tail -n 1 | cut -f 1; }
check_public() {
  local public
  git fetch --quiet origin main || fail "could not fetch main from GitHub"
  public="$(public_tag)" || fail "could not ask GitHub for its tags"
  git merge-base --is-ancestor "$head" origin/main && [ "$public" = "$head" ] \
    || fail "$tag at $commit is not on GitHub's main: push it first (--push)"
}

if [ "$deploy" -eq 1 ]; then
  [ -n "$tag" ] || fail "HEAD ($commit) is not a release/v* tag: tag the release (--tag 0.2)"
  [ "$dirty" -eq 0 ] || fail "a tagged release is built from the tag alone: commit or stash the changes"
fi
if [ "$push" -eq 1 ]; then
  [ "$dirty" -eq 0 ] || fail "refusing to push with uncommitted changes: what is tested would not be what is pushed"
  [ "$git_branch" != HEAD ] || fail "HEAD is on no branch, so there is none to push"
fi
if [ -n "$tag" ] && [ $((deploy + push)) -gt 0 ]; then
  public="$(public_tag)" || fail "could not ask GitHub for its tags"
  [ -z "$public" ] || [ "$public" = "$head" ] || fail "$tag is another commit on GitHub (${public:0:7}), not HEAD ($commit)"
fi
if [ "$deploy" -eq 1 ]; then
  if [ "$push" -eq 1 ]; then
    [ "$git_branch" = main ] || fail "testers get what is on main, and this is $git_branch"
    git fetch --quiet origin main || fail "could not fetch main from GitHub"
    git merge-base --is-ancestor origin/main "$head" || fail "GitHub's main has commits that are not in HEAD ($commit)"
  else
    check_public
  fi
fi

# Google Play wants a number that grows with each upload: 0.2 is 200, 0.2.1 is 201, 1.0 is 10000.
version="" code=1
if [ -n "$tag" ] && [ "$dirty" -eq 0 ]; then
  version="${tag#release/v}"
  [[ "$version" =~ ^([0-9]+)\.([0-9]{1,2})(\.([0-9]{1,2}))?$ ]] || fail "$tag is no version like 0.2 or 0.2.1"
  code=$((10#${BASH_REMATCH[1]} * 10000 + 10#${BASH_REMATCH[2]} * 100 + 10#${BASH_REMATCH[4]:-0}))
fi

# One after the other: many tests wait for something, and fail when shrinking the app takes the whole computer.
echo "== Test"
./gradlew testDebugUnitTest lintDebug --console=plain -q -Pmap.file="$map" || fail "a test failed"
echo "== Build"
./gradlew bundleRelease --console=plain -q -Prelease.name="${version:-$commit}" -Prelease.code="$code" -Pmap.file="$map" \
  || fail "the build failed"
mkdir -p "$OUT"
bundle="$OUT/mesh-node-${version:-$commit}.aab"
cp app/build/outputs/bundle/release/app-release.aab "$bundle"

echo "== Check $bundle"
inside() { unzip -p "$bundle" "$1"; }
inside base/assets/map.kmz | cmp -s - "$map" || fail "the map in the bundle is not $map"
[ "$(inside base/manifest/AndroidManifest.xml | grep -acF "${version:-$commit}")" -gt 0 ] || fail "the bundle does not carry the version ${version:-$commit}"
[ "$(inside base/manifest/AndroidManifest.xml | grep -acF NetworkActivity)" -eq 0 ] || fail "the entry for the simulator is in the bundle"
host="$(sed -n 's/^radio\.host=//p' local.properties 2> /dev/null || true)"
[ -z "$host" ] || [ "$(inside 'base/dex/*' | grep -acF -- "$host")" -eq 0 ] || fail "the address of your own radio is in the bundle"
if [ -n "$keystore" ]; then
  # Google signs what the watches get. This key only proves that the upload comes from us.
  jarsigner -keystore "$keystore" -storepass:env MESHNODE_UPLOAD_PASSWORD "$bundle" upload > /dev/null || fail "could not sign the bundle"
  signed="$(jarsigner -verify "$bundle")" && grep -q "jar verified" <<< "$signed" || fail "the signature of the bundle does not verify"
fi

if [ -z "$notes" ]; then
  previous="$(git describe --tags --abbrev=0 --match 'release/v*' HEAD^ 2> /dev/null || true)"
  notes="First version for testers"
  [ -z "$previous" ] || notes="$(git log --format='- %s' "$previous..HEAD")"
fi
notes="${notes:0:500}" # no more fits

echo "   version  ${version:-none, so not for the store} (number $code)"
echo "   commit   ${tag:+$tag }$commit on $git_branch$([ "$dirty" -eq 0 ] || echo ' (with uncommitted changes)')"
echo "   map      ${map#"$ROOT/"}$([ "$map" = "$ROOT/maps/sample.kmz" ] || echo ' (EVERY TESTER GETS THIS MAP)')"
echo "   signed   $([ -n "$keystore" ] && echo 'with the upload key' || echo 'no: MESHNODE_UPLOAD_KEYSTORE is not set')"
echo "   size     $(($(stat -c %s "$bundle") / 1024)) KB"
echo "   notes    ${notes//$'\n'/$'\n'            }"

# Both by the commit that was built: HEAD may have moved on meanwhile. Either the branch and the tag reach GitHub, or neither does.
tag_and_push() {
  if [ -n "$tag" ] && ! git rev-parse -q --verify "refs/tags/$tag" > /dev/null; then
    git tag "$tag" "$head" || fail "could not create $tag"
    echo "   $tag created at $commit"
  fi
  [ "$push" -eq 1 ] || return 0
  git push --atomic origin "$head:refs/heads/$git_branch" ${tag:+"refs/tags/$tag"} || fail "could not push $git_branch${tag:+ and $tag} to origin"
  echo "   pushed $git_branch${tag:+ and $tag}"
}

if [ "$deploy" -ne 1 ]; then
  tag_and_push
  echo "Built and checked; not uploaded (--build-only)."
  exit 0
fi

echo "== Upload"
if [ "$yes" -ne 1 ]; then
  read -r -p "$([ "$push" -eq 1 ] && echo "Push $git_branch and $tag to GitHub, and upload" || echo Upload) $tag $commit to Google Play, track '$track'$([ "$status" = completed ] || echo ', as a draft')? [y/N] " answer || true
  case "$answer" in y|Y|yes) ;; *) echo "Not uploaded."; exit 1 ;; esac
fi
tag_and_push
check_public

# Signs in as the service account: a statement signed with its key gives a token for some minutes. Neither shows in the list of processes.
base64url() { openssl base64 -A | tr '+/' '-_' | tr -d '='; }
statement="$(printf '{"alg":"RS256","typ":"JWT"}' | base64url).$(jq -cj --argjson now "$(date +%s)" '{
  iss: .client_email, scope: "https://www.googleapis.com/auth/androidpublisher", aud: "https://oauth2.googleapis.com/token",
  iat: $now, exp: ($now + 1200)}' "$account" | base64url)"
signature="$(printf %s "$statement" | openssl dgst -sha256 -sign <(jq -r .private_key "$account") | base64url)"
token="$(printf 'grant_type=urn:ietf:params:oauth:grant-type:jwt-bearer&assertion=%s' "$statement.$signature" \
  | curl -sS --max-time 60 -d @- https://oauth2.googleapis.com/token | jq -r '.access_token // empty')"
[ -n "$token" ] || fail "Google does not accept the service account"

# api <method> <path> [curl options]: prints the answer, or stops with what Google says.
api() {
  local method="$1" path="$2" answer code message
  shift 2
  answer="$(curl -sS --max-time 300 -X "$method" -H @<(printf 'Authorization: Bearer %s\n' "$token") -w '\n%{http_code}' "$@" "$API/$path")" \
    || fail "no answer from Google Play"
  code="${answer##*$'\n'}" answer="${answer%$'\n'*}"
  if [ "$code" != 200 ]; then
    message="$(jq -r '.error.message // empty' <<< "$answer" 2> /dev/null || true)"
    case "$message" in
      *"ackage not found"*) message+=" (the very first build has to be uploaded by hand, see --help)" ;;
      *"draft app"*) message+=" (until the app is set up in Play Console, use --draft)" ;;
    esac
    fail "Google Play answered $code: ${message:-nothing more}"
  fi
  printf '%s' "$answer"
}

# All of it is one edit, and testers see nothing of it before the commit at the end.
app="androidpublisher/v3/applications/$PACKAGE"
json=(-H 'Content-Type: application/json')
edit="$(api POST "$app/edits" "${json[@]}" -d '{}')"
edit="$(jq -r .id <<< "$edit")"
uploaded="$(api POST "upload/$app/edits/$edit/bundles?uploadType=media" -H 'Content-Type: application/octet-stream' --data-binary "@$bundle")"
[ "$(jq -r .versionCode <<< "$uploaded")" = "$code" ] || fail "Google Play read another version number from the bundle than $code"
release="$(jq -n --arg track "$track" --arg name "$version" --arg code "$code" --arg status "$status" --arg notes "$notes" \
  '{track: $track, releases: [{name: $name, versionCodes: [$code], status: $status, releaseNotes: [{language: "en-US", text: $notes}]}]}')"
api PUT "$app/edits/$edit/tracks/${track/:/%3A}" "${json[@]}" -d "$release" > /dev/null
api POST "$app/edits/$edit:commit" "${json[@]}" -d '{}' > /dev/null

echo "Uploaded $tag $commit to '$track'$([ "$status" = completed ] || echo ' as a draft: roll it out in Play Console')."
