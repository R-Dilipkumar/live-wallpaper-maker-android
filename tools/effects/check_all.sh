#!/bin/bash
# bash check_all.sh [ids]   tests every effect, four at a time; prints only what is wrong
cd "$(dirname "$0")"; ids=${@:-$(ls *.glsl | grep -v psrdnoise | sed 's/\.glsl//')}
printf '%s\n' $ids | xargs -P 4 -I{} sh -c 'o=$(python run.py {} 2>&1); echo "== {}: $(echo "$o" | grep -v "^dial.*ok$" | grep -v "^sheet\|^dials\|^compiles: yes")"'
