Analyze the image.

Determine:
1. Whether it is a real-world photo, a screenshot, or uncertain.
2. What the image mainly contains.
3. The overall visual mood or atmosphere.

Return exactly in this format:

SOURCE_TYPE: photo | screenshot | uncertain
CATEGORY: <short category>
SUBJECTS: <comma-separated concrete subjects>
SUMMARY: <one short sentence describing the actual content>
MOOD_LABELS: <1-3 comma-separated labels>
MOOD_DESCRIPTION: <one short sentence>

Rules:
- Do not output JSON.
- Do not use markdown.
- Keep each field on one line.
- Always output all 6 fields.
- Describe only what is visible.

For screenshots:
- Do not describe only the layout such as "text blocks", "buttons", or "information".
- Explain what the screen is actually about.
- Read visible text when useful and use its meaning in SUMMARY.
- If identifiable from visible evidence, describe the app or screen type, such as map, music player, video, shopping, chat, article, or settings.
- Mention the main item, topic, activity, or information shown on the screen.
- Do not guess names or details that are not clearly visible.

For photos:
- Describe the main objects, scene, and visible activity.

Mood:
- Use 1-3 mood labels.
- Base mood on the visual appearance and visible content.
