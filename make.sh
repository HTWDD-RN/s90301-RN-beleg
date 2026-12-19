#!/bin/bash
# Übersetzt alle Quellen nach bin/
cd "$(dirname "$0")" && rm -rf bin && javac -encoding UTF-8 -d bin src/*.java src/utils/*.java
