(function(parent, window, document) {
    'use strict';

    const

        // Namespace
        self = parent.Previewer = parent.Previewer || {},

        data = {
            $contentDiv: $('#content')
        },

        // Suspend/resume keyboard shortcuts via keyboard.js exports. MFP uses
        // triggerHandler() internally so its events do not bubble to document —
        // the only reliable hook is the callbacks option passed to magnificPopup().
        onMfpOpen = () => {
            parent.Keyboard && parent.Keyboard.suspend();
        },

        onMfpAfterClose = () => {
            parent.Keyboard && parent.Keyboard.resume();
        },

        // One detached <video>/<audio> for a media resource, handed to MFP as the popup's
        // content. MFP's inline handler only does its placeholder/restore dance when the
        // element has a parent, so a detached one is used as is.
        //
        // This replaces `type: 'iframe'`, where the player was the browser's own media viewer
        // inside an iframe pointed at /api/v1/download. That URL redirects to a presigned S3
        // URL, so the iframe's document was cross-origin: the sizing and autoplay that used to
        // live here ran through $(iframe).contents(), which returns an empty set cross-origin
        // and therefore did nothing for any file not served out of the local cache — and only
        // favorites are cached. Owning the element means both actually apply.
        buildMediaPlayer = (href) => {
            const isAudio = /\.mp3(\?|$)/i.test(href),
                $player = $(isAudio ? '<audio></audio>' : '<video></video>')
                    .attr('src', href)
                    .attr('controls', 'controls')
                    .attr('autoplay', 'autoplay')
                    .attr('preload', 'metadata');

            if (!isAudio) {
                // Without playsinline, iOS Safari on iPhone will not play the video in the
                // page at all: playback is only allowed fullscreen.
                $player.attr('playsinline', 'playsinline');

                // Muted, and only for video — muting an audio preview would leave nothing to
                // preview. Setting the property is what actually mutes: the muted content
                // attribute only takes effect when it is already present as the element is
                // created, which cannot happen here because jQuery creates the element and
                // then sets attributes on it. The attribute is set alongside so the markup
                // says what the element is doing. Muting is also what lets the autoplay above
                // fire, since browsers block autoplay of audible media.
                $player.prop('muted', true).attr('muted', 'muted');
            }

            return $('<div class="mfp-media-scaler"></div>').append($player);
        },

        // Removing a media element from the document does pause it, but only once the UA
        // reaches a stable state, and removalDelay keeps the markup in place while the popup
        // fades out. Pause up front so closing silences the player at once.
        stopMedia = () => {
            $('.mfp-media-scaler').find('video, audio').each(function() {
                this.pause();
            });
        },

        init = () => {
            // Collect all previewable image resources
            const $imageLinks = data.$contentDiv.find('a[data-resource-type="FILE"]').filter(function() {
                return this.href.match(/\.(gif|jpe?g|tiff|png|webp)$/i);
            });
            // Show image resources in a Magnific Popup lightbox with gallery navigation
            $imageLinks.magnificPopup({
                type: 'image',
                gallery: {
                    enabled: true,
                    navigateByImgClick: true,
                    preload: [0, 1],
                    tCounter: '',
                    arrowMarkup: ''
                },
                image: {
                    titleSrc: (item) => item.el.attr('title') || ''
                },
                callbacks: {
                    open: onMfpOpen,
                    afterClose: onMfpAfterClose
                },
                showCloseBtn: false,
                closeBtnInside: true,
                closeOnContentClick: false,
                mainClass: 'mfp-fade',
                removalDelay: 100
            });

            // Collect all previewable media resources
            const $mediaLinks = data.$contentDiv.find('a[data-resource-type="FILE"]').filter(function() {
                return this.href.match(/\.(mp4|mp3)$/i);
            });
            // Show media in a Magnific Popup holding a real player
            $mediaLinks.magnificPopup({
                type: 'inline',
                // No gallery, unlike images: left and right belong to the player, for seeking.
                // Enabling it binds MFP's own document-level keydown to prev/next — MFP binds
                // that unconditionally — and a focused player and the gallery would then both
                // act on the same key. It never looked that way before only because the player
                // sat in an iframe, where it swallowed the keys instead of sharing them.
                //
                // Leaving the gallery off also means MFP never parses the neighbouring items,
                // so no player is ever built for a file nobody opened. One would start
                // fetching the moment it had a src, even detached from the document, and that
                // fetch is a GET /api/v1/download: a DynamoDB write on a table at the
                // provisioned limit, plus an Intelligent-Tiering touch.
                gallery: {
                    enabled: false
                },
                callbacks: {
                    // Fires after MFP has read the href into item.src and settled item.type,
                    // so this is the hook that replaces both.
                    elementParse: (item) => {
                        const href = item.src;

                        item.type = 'inline';
                        item.src = buildMediaPlayer(href);
                    },
                    open: onMfpOpen,
                    close: stopMedia,
                    afterClose: onMfpAfterClose
                },
                showCloseBtn: false,
                closeBtnInside: true,
                closeOnContentClick: false,
                // mfp-media is what the stylesheet hangs the player's sizing off, rather than
                // MFP's generic .mfp-inline-holder, which would catch any other inline popup.
                mainClass: 'mfp-fade mfp-media',
                removalDelay: 100
            });
        };

    init();

})(Onyx.App || {}, this, this.document);
