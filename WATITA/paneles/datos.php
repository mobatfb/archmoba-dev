<?php defined('WATITA_VIEW') || exit; ?>
<script type="application/json" id="watitaData"><?= json_encode([
    'published' => $published,
    'descriptions' => (object) $descriptions,
    'hashtags' => (object) $hashtags,
    'commentCounts' => (object) $commentCounts,
    'viewCounts' => (object) $viewCounts,
    'account' => $demoAccount,
    'social' => $social,
    'token' => $publishToken,
], JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE | JSON_HEX_TAG | JSON_HEX_AMP | JSON_HEX_APOS | JSON_HEX_QUOT | JSON_INVALID_UTF8_SUBSTITUTE) ?></script>
