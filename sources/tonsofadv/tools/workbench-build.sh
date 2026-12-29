#!/bin/bash
# usage: build.sh <project-dir> <label> <java> <outdir>
set -e
PROJ=$1; LABEL=$2; JAVA=$3; OUTD=$4
R=EeeeeeruKi/mc-build-uploads
WORK=$(mktemp -d)
(cd "$PROJ" && zip -qr "$WORK/source.zip" . \
  -x 'build/*' '*/build/*' '.gradle/*' '*/.gradle/*' 'run/*' 'runs/*' 'out/*' 'bin/*' 'logs/*' \
     '.idea/*' '.vscode/*' '.git/*' '*.DS_Store' '__MACOSX/*')
STAMP=$(TZ=Asia/Tokyo date +%Y%m%d-%H%M%S)-$(openssl rand -hex 2)
REF=upload/$STAMP
cd "$WORK" && git init -q && git checkout -q --orphan "$REF" \
  && git add source.zip \
  && git -c user.name=EeeeeeruKi -c user.email=338085563+EeeeeeruKi@users.noreply.github.com commit -q -m "Upload: $LABEL" \
  && git remote add origin https://github.com/$R \
  && git push -q origin "$REF"
SINCE=$(date -u +%Y-%m-%dT%H:%M:%SZ)
gh api -X POST repos/$R/actions/workflows/upload-build.yml/dispatches \
  -f ref=main -f "inputs[upload_ref]=$REF" -f "inputs[label]=$LABEL" \
  -f "inputs[java_version]=$JAVA" -f "inputs[gradle_task]=build"
sleep 20
RUN=""
for i in $(seq 1 60); do
  RUN=$(gh api "repos/$R/actions/runs?per_page=10" --jq \
    "[.workflow_runs[] | select(.display_title==\"$LABEL\" and .created_at >= \"$SINCE\")][0] | \"\(.id) \(.status) \(.conclusion)\"")
  case "$RUN" in *completed*) break;; esac
  sleep 15
done
echo "RUN: $RUN"; ID=${RUN%% *}
gh api repos/$R/actions/runs/$ID/jobs --jq '.jobs[0].steps[] | "\(.conclusion)\t\(.name)"'
case "$RUN" in
  *success*)
    mkdir -p "$OUTD"
    gh api repos/$R/releases/tags/build-$STAMP --jq '.assets[] | "\(.id) \(.name)"' | while read -r AID NAME; do
      gh api -H "Accept: application/octet-stream" repos/$R/releases/assets/$AID > "$OUTD/$NAME"
    done
    ls -la "$OUTD";;
  *)
    JOB=$(gh api repos/$R/actions/runs/$ID/jobs --jq '.jobs[0].id')
    gh api repos/$R/check-runs/$JOB/annotations --jq \
      '.[] | select(.annotation_level=="failure" or (.annotation_level=="warning" and (.title // "")=="Gradle")) | "[\(.annotation_level)] \(.path):\(.start_line) \(.title // "")\n\(.message)\n"'
    exit 1;;
esac
