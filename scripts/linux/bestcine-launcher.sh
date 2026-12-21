#!/bin/sh
# Launcher used inside the BestCine Flatpak bundle
if [ -x /app/opt/BestCine/bin/BestCine ]; then
    exec /app/opt/BestCine/bin/BestCine "$@"
elif [ -x /app/opt/BestCine/bin/bestcine ]; then
    exec /app/opt/BestCine/bin/bestcine "$@"
else
    exec /app/opt/BestCine/bin/Nuvio "$@"
fi
