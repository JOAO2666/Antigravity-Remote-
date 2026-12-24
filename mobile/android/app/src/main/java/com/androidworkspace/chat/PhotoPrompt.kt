package com.androidworkspace.chat

// Antigravity's stream-json accepts text blocks only. Use the built-in file
// viewer on a private PRoot-visible copy. Keep these hints off the UI.
internal fun withImageReferences(prompt: String, images: List<String>): String = buildString {
    append(prompt)
    for (path in images) append("\nAttached image. Inspect with view_file before answering: @").append(path)
}

private val generatedImageReference =
    Regex("""(?m)^Attached image\. Inspect with view_file before answering: @/[^\r\n]*/\.agy-photo-[0-9]+\.(?:jpg|png|webp)\r?$""")

internal fun withoutImageReferences(prompt: String): String = generatedImageReference.replace(prompt, "").trimEnd()
