# LocalAIAgent

***

## Description
Module for use AI agent in NetBeans


## Features

- [X] Different AI provider
- [x] Pretty result output
- [x] Wrapped resource list with automatic row-height updates
- [ ] Netbeans toolchain (dev in progress)
- [x] IDE parser validation for individual files and project-wide scans
- [x] Multi-project agent (project list, per-project paths, revocation)
- [x] Improved drag-and-drop project/resource detection
- [x] Multimodal image and PDF input for capable models
- [x] Sound notification on agent completion
- [ ] Voice input
- [ ] Preconfigured profiles for develop
- [ ] Sub agents run

## Multimodal input

Capable models can accept media and document attachments. The current
implementation supports image and PDF attachments when the selected model's
saved `input_modalities` settings explicitly report support.

Text-only models and models with unknown capabilities fail closed: media bytes
are not sent. Audio and video readers are currently stubs. DOC, DOCX, ODT, and
RTF attachments are not supported by the current transport.


It will be developed by my self needs. Main target is for use llama.cpp 
provider for agent usage.


![screen](screen2.jpg)
