# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Stack

Interactive HTML/CSS/JS Android mobile prototype (with complete design system and UX architecture) for design validation; target production platform is native Android (Jetpack Compose, Material Design 3).

## Users

Personal home cook using an Android phone who regularly asks LLMs (ChatGPT, Gemini, Claude, etc.) to generate or adapt recipes, and then cooks directly from them in the kitchen. Currently has no dedicated place to save those recipes—they get lost in chat history—and struggles to follow raw chat text while actively cooking.

## Product Purpose

A fast, curated, personal Android recipe vault and kitchen companion that turns pasted or shared LLM recipe text into a clean, permanent, cook-ready recipe in seconds, and makes following it at the stove effortless.

## Positioning

Purpose-built for the LLM-to-kitchen workflow: zero-friction import from raw chat/markdown text (no mandatory food photo, no tedious 15-field form), automatic parsing of ingredients, quantities, steps, and durations, paired with a high-legibility, messy-hand-friendly Cook Mode.

## Operating Context

- **Capture & Browse**: On the couch, commuting, or at the grocery store—pasting a recipe from an LLM chat or sending it via Android Share Sheet, then quickly retrieving saved recipes by name, ingredient, tag, or prep time.
- **Active Cooking**: In the kitchen under bright overhead or warm under-cabinet lighting, phone resting on the counter at arm's length, hands wet or floury, juggling multiple steps and timers while occasionally scaling servings on the fly.

## Capabilities and Constraints

- **Instant LLM Paste / Share Import & Prompt Template**: Paste raw text or markdown (or receive via Android `ACTION_SEND` Share Sheet from Gemini/ChatGPT/Claude) and auto-structure into title, servings, prep/cook time, ingredients with numeric quantities, and numbered steps with detected timers. Includes a built-in one-tap Prompt Template (single recipe + reusable system instructions for Gems/Custom GPTs).
- **Photo-Ready & Photo-Optional**: Dedicated photo slots in Library (thumbnail + time pill) and Detail (hero photo + camera/gallery picker), with graceful fallback to a clean Time Medallion when no photo exists yet.
- **Personal Notes ("Appunti per il me del futuro")**: Editable personal notes attachable anywhere — both at the recipe level and directly on individual cooking steps (viewable and editable inside Detail and Cook Mode).
- **Quick Edit & Local Backup**: Fast inline editing of title, servings, time, category, ingredients, and steps (with `[timer: X min]`), plus zero-account local JSON/Markdown backup via Android Storage Access Framework.
- **Cook Mode**:
  - Screen always on (wakelock) indicator and toggle.
  - Large, high-contrast step-by-step view readable from arm's length.
  - Interactive ingredient checklist plus contextual inline ingredient doses inside each step.
  - Inline tappable timers extracted directly from step durations (supporting multiple concurrent timers).
  - Live portion scaling that recalculates all ingredient quantities immediately.
  - Messy-hand ergonomics: oversized 48dp+ touch targets, wide swipe/tap areas for Next/Previous step, zero fiddly gestures.
- **Native Android Conventions**: Material Design 3 navigation, system back gesture, edge-to-edge layout, first-class Light and Dark themes, sp-based typography scaling.
- **Local-First**: Fast offline access on device, no account wall required.

## Evidence on Hand

Greenfield personal project. Prototype uses realistic, full-fidelity synthetic Italian recipes (including sample LLM-generated markdown recipes for testing the paste/import flow).

## Product Principles

1. **Chat to stove in seconds**: Eliminate every unnecessary field between copying an LLM recipe and cooking it.
2. **Arm's-length legibility**: When Cook Mode starts, chrome recedes and the active step, its doses, and its timer command the screen.
3. **Typography over stock photography**: Every recipe card feels intentional and scannable even with zero photos.
4. **Messy-hand ergonomics**: Every in-kitchen action is reachable with a knuckle or thumb on oversized targets.
5. **Native Android speed and rhythm**: Grounded in Material Design 3 patterns, tonal elevation, and crisp state feedback.
