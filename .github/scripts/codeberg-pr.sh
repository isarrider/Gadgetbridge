#!/usr/bin/env bash
# Used by .github/workflows/codeberg-pr.yml, see there.
#
# It is deliberately cautious:
#   - all checks come first, so nothing is sent to Codeberg if one of them fails
#   - it never replaces a branch on Codeberg, except with the mode "Replace the branch", for example after
#     squashing the commits. That needs the ID of the commit that is there now, and fails if it is another one
#   - it refuses branches that contain the workflows or notes of this fork
#   - it doesn't open a second pull request for the same branch

set -euo pipefail

CODEBERG_URL=${CODEBERG_URL:-https://codeberg.org}
CODEBERG_USER=${CODEBERG_USER:-isarrider}
UPSTREAM=${UPSTREAM:-Freeyourgadget/Gadgetbridge}
FORK=${FORK:-$CODEBERG_USER/Gadgetbridge}
SUMMARY=${GITHUB_STEP_SUMMARY:-/dev/stdout}
MAX_COMMITS=20

fail() {
    echo "::error::$1"
    echo "❌ $1" >> "$SUMMARY"
    exit 1
}

# ---- checks ----

[[ $BRANCH =~ ^[A-Za-z0-9._-]+$ ]] || fail "The name of the branch may only have letters, digits, dots, dashes and underscores."
[[ $BRANCH != master ]] || fail "Not master. A pull request needs its own branch."

text_file=.github/codeberg/$BRANCH.md
[[ -f $text_file ]] || fail "There is no text for this branch: $text_file is missing on master."

if [[ $MODE == "Replace the branch" ]]; then
    [[ ${REPLACES:-} =~ ^[0-9a-f]{40}$ ]] || fail "To replace the branch, the full ID of the commit that is on Codeberg now is needed."
fi

title=$(head -n 1 "$text_file" | sed 's/^# *//')
[[ -n $title ]] || fail "The first line of $text_file must be the title."

# A line that starts with [tested] is only true if somebody has tested it
if [[ $TESTED == true ]]; then
    body=$(tail -n +2 "$text_file" | sed 's/^\[tested\] *//')
else
    body=$(tail -n +2 "$text_file" | sed '/^\[tested\]/d')
fi
# No empty lines at the start, and not more than one in a row
body=$(printf '%s\n' "$body" | cat -s | sed '/./,$!d')

git fetch --quiet --no-tags origin "+refs/heads/$BRANCH:refs/remotes/origin/$BRANCH" \
    || fail "There is no branch $BRANCH in this repository."
git fetch --quiet --no-tags "$CODEBERG_URL/$UPSTREAM.git" +refs/heads/master:refs/remotes/upstream/master \
    || fail "Could not read the official version from Codeberg. Try again later."

commit=$(git rev-parse "refs/remotes/origin/$BRANCH")
base=$(git merge-base upstream/master "$commit") || fail "The branch has nothing in common with the official version."
count=$(git rev-list --count "upstream/master..$commit")
[[ $count -gt 0 ]] || fail "The official version already has everything of this branch."
[[ $count -le $MAX_COMMITS ]] || fail "The branch has $count commits that are not in the official version. That is too much, it is probably based on the wrong branch."

files=$(git diff --name-only "$base" "$commit")
if grep -qE '^(\.github/|FORK\.md$|BAND-9-ACTIVE\.md$)' <<< "$files"; then
    fail "The branch contains the workflows or notes of this fork. It must be based on the official version."
fi

if ! git merge-tree --write-tree upstream/master "$commit" > /dev/null; then
    fail "The branch has a conflict with the current official version."
fi

{
    echo "## $title"
    echo
    printf '%s\n' "$body"
    echo
    echo "## Changes"
    echo
    echo '~~~text'
    git log --reverse --format='%h %an: %s' "upstream/master..$commit"
    echo
    git diff --stat "$base" "$commit"
    echo '~~~'
    echo
} >> "$SUMMARY"

if [[ $MODE == "Check only" ]]; then
    echo "✅ Everything is fine. Nothing was sent to Codeberg." >> "$SUMMARY"
    exit 0
fi

# ---- copy the branch ----

[[ -n ${CODEBERG_TOKEN:-} ]] || fail "The secret CODEBERG_TOKEN is missing."

# Git asks this script for the password, so that the token is in no command and in no address
askpass=$(mktemp)
trap 'rm -f "$askpass"' EXIT
printf '#!/bin/sh\nprintf "%%s\\n" "$CODEBERG_TOKEN"\n' > "$askpass"
chmod 700 "$askpass"

push_url=${CODEBERG_PUSH_URL:-${CODEBERG_URL/:\/\//:\/\/$CODEBERG_USER@}}
lease=()
if [[ $MODE == "Replace the branch" ]]; then
    lease=("--force-with-lease=refs/heads/$BRANCH:$REPLACES")
fi
GIT_ASKPASS=$askpass GIT_TERMINAL_PROMPT=0 git push "${lease[@]}" "$push_url/$FORK.git" "$commit:refs/heads/$BRANCH" \
    || fail "Codeberg did not accept the branch. Either the token is wrong or expired, or the branch there has other commits."

compare_url=$CODEBERG_URL/$UPSTREAM/compare/master...$CODEBERG_USER:$BRANCH
echo "✅ The branch is on Codeberg. [Compare it with the official version]($compare_url)" >> "$SUMMARY"

if [[ $MODE != "Open the PR" ]]; then
    exit 0
fi

# ---- open the pull request ----

response=$(mktemp)
trap 'rm -f "$askpass" "$response"' EXIT

# The header comes from a file descriptor, so that the token is in no command here either
status=$(jq -n --arg title "$title" --arg body "$body" --arg head "$CODEBERG_USER:$BRANCH" \
        '{title: $title, body: $body, head: $head, base: "master"}' \
    | curl --silent --show-error --max-time 120 --output "$response" --write-out '%{http_code}' \
        --header @<(printf 'Authorization: token %s\n' "$CODEBERG_TOKEN") \
        --header 'Content-Type: application/json' \
        --data-binary @- \
        "$CODEBERG_URL/api/v1/repos/$UPSTREAM/pulls") || status=000

case $status in
    201)
        url=$(jq -r '.html_url' "$response")
        echo "::notice::The pull request is open: $url"
        echo "🎉 **[The pull request is open]($url)**" >> "$SUMMARY"
        ;;
    409)
        fail "There is already a pull request for this branch. Its commits were updated, but the text was not changed."
        ;;
    *)
        message=$(jq -r '.message // empty' "$response" 2> /dev/null | head -c 300 || true)
        fail "Codeberg did not open the pull request ($status $message). The branch is there, so it can be opened by hand: $compare_url"
        ;;
esac
