# Official studio cover (0.5.2)

The default artwork is assets/cover/RYANEXXSETMUSIC_COVER.jpg (1000 × 1000 JPEG; converted from the original approved studio image). config/default_cover.json records its verified SHA-256 and dimensions.

New autonomous sessions copy it to COVER.jpg and preserve a revision snapshot. An existing valid project COVER.jpg is retained. Every produced WAV, MP3 and FLAC in an autonomous export folder, including stems and A/B previews, receives the same front-cover image. Single-track exports and older session renderers use the global default. Source recordings and instrumental originals remain untouched.

MP3 uses ID3 APIC, FLAC uses native PICTURE metadata, WAV uses an ID3 chunk. Mutagen edits metadata only; there is no re-encoding. Cover bytes are verified after writing. WAV artwork support depends on the player. The image is also embedded into the offline HTML, and the ZIP contains the cover and revision snapshot. The manifest records the SHA-256 and each tagged output. No fabricated artist/album credits are assigned.

Install requirements.txt before running. Tests compare decoded audio SHA-256 before/after tagging, verify front artwork and check autonomous packaging. Existing audio files are not retroactively modified.