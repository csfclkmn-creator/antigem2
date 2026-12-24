#!/bin/bash
cd /tmp/phonescripts
OTHER="Antigravity/Song About A Lion"
python3 measure.py "Claude/Read each of these files" m_claude "$OTHER"
python3 measure.py "Codex/Read each of these files" m_codex "$OTHER"
python3 measure.py "OpenCode/Summarizing npm-lib" m_opencode "$OTHER"
python3 measure.py "All/Read and summarize npm CLI files" m_dsh "$OTHER"
python3 measure.py "Antigravity/Reviewing Npm-Lib" m_agy "Antigravity/Greeting And Initial"
echo ALL MEASURED
