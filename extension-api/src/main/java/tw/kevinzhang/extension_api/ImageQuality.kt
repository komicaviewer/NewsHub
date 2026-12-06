package tw.kevinzhang.extension_api

/** Which image of a [tw.kevinzhang.extension_api.model.Paragraph.ImageInfo] the app renders. */
enum class ImageQuality {
    /** The thumbnail; falls back to the original when a Source supplies none. */
    THUMBNAIL,

    /** The full-resolution original. */
    ORIGINAL,
}
