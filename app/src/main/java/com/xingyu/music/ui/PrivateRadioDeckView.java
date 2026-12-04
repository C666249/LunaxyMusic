package com.xingyu.music.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.SeekBar;
import android.widget.ScrollView;
import com.xingyu.music.model.LyricLine;
import com.xingyu.music.model.PlaybackSnapshot;

import com.xingyu.music.ui.ImageLoader;
import com.xingyu.music.model.Song;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** V110: FMV-CARD-SWAP-001 adapted to native Views; retains the identity of every visible track card. */
public final class PrivateRadioDeckView extends FrameLayout {
    public interface Listener {
        void onExit();
        void onPositionChanged(int index);
        void onNeedMore();
        void onPlay(Song song);
        void onTogglePlayback();
        void onToggleFavorite(Song song);
        void onSeek(long positionMs);
        void onLyricsRequested(Song song, LyricsCallback callback);
        void onLyricSeek(Song song, long positionMs);
        /** V114: render a radio-only opaque underlay behind the starfield during the reveal. */
        void onDiscoveryProgress(float progress);
    }

    public interface LyricsCallback { void onLoaded(List<LyricLine> lines, String message); }

    private static final int LOOKAHEAD = 4;
    // V117 adds a third presentation mode; the original V115/V113 modes remain intact.
    // A new preference key selects the new default once for existing V116 installs,
    // then preserves each user's V117 choice independently of playback/library data.
    private static final int MODE_REVEAL = 0;
    private static final int MODE_CUBE = 1;
    private static final int MODE_SPACE = 2;
    // V118: faithful V113 hinged dual-plane 3D perspective with NO midpoint Z swap.
    private static final int MODE_DEEP_CUBE = 3; // restored: original V118 strong-perspective twin face
    private static final int MODE_BOX_HINGE = 4; // V119 moving hinge, preserved as a separate option
    private static final String MODE_PREFS = "private_radio_visual_preferences";
    private static final String MODE_KEY = "transition_mode_v120";
    // V113: a private two-face perspective space; player, lyrics and radio discovery share one view.
    private final FrameLayout playerFace;
    private final FrameLayout discoveryFace;
    private final ScrollView discoveryScroll;
    private final LinearLayout discoveryRows;
    private final TextView discoveryCount;
    private final TextView discoveryLoadingText;
    private final LinearLayout discoveryFooter;
    private final StarfieldView rotatingPlayerStars;
    private final GradientDrawable standardDiscoverySurface;
    private final GradientDrawable spaceDiscoverySurface;
    private final GradientDrawable spacePlayerSurface;
    private final LifecycleStatusView discoveryLoadingGlyph;
    private ValueAnimator faceAnimator;
    private float faceProgress;
    private float gestureDownX, gestureDownY;
    private long gestureDownAt;
    private boolean horizontalGesture, eligibleHorizontalGesture, gestureInitiallyOpened;
    private boolean discoveryRowsReady;
    private int requestedAtSize = -1;
    private int shownRowsSize = -1;
    private float listDownY;
    private final FrameLayout stage;
    private final LinearLayout playerContent;
    private final LinearLayout discoveryContent;
    private boolean initialDeckPresented;
    private int initialDeckGeneration;
    private final TextView title, subtitle, position, status;
    private final FrameLayout previousButton, playButton, nextButton, favoriteButton, modeButton;
    private final FrameLayout modeOverlay, modeSheet;
    private boolean modeSheetClosing;
    private ValueAnimator modeSheetAnimator;
    private int transitionMode;
    private final IconView playIcon, favoriteIcon;
    private final SeekBar seek;
    private final TextView elapsed, duration;
    private boolean playing, scrubbing;
    private int coverAccent = 0;
    private final Map<Integer, CardLyrics> cardLyrics = new HashMap<>();
    private long progressMs, durationMs;
    private final Map<Integer, FrameLayout> cards = new HashMap<>();
    private final List<Song> tracks = new ArrayList<>();
    private Listener listener;
    private int index;
    private boolean loading;
    // V118: velocity-aware deck physics. The parent stage must not clip artwork
    // while the foreground exits; the cover itself keeps its rounded outline.
    private float startY, startX;
    private float lastCardDragX, lastCardDragY;
    private long downAt;
    private VelocityTracker cardVelocity;
    private boolean cardExitAnimating;
    private int outgoingTrackIndex = -1;
    private int motionGeneration;
    // V123: buffer one transport press while the physical two-card flight settles.
    private int queuedTransportStep;

    public PrivateRadioDeckView(Context c) {
        super(c);
        setClipChildren(false);
        setClipToPadding(false);
        // Full-screen starfield belongs to MainActivity; this view must stay transparent.
        setBackgroundColor(Color.TRANSPARENT);
        transitionMode = c.getSharedPreferences(MODE_PREFS, Context.MODE_PRIVATE)
                .getInt(MODE_KEY, MODE_DEEP_CUBE);
        if (transitionMode != MODE_REVEAL && transitionMode != MODE_CUBE
                && transitionMode != MODE_SPACE && transitionMode != MODE_DEEP_CUBE
                && transitionMode != MODE_BOX_HINGE) transitionMode = MODE_DEEP_CUBE;
        LinearLayout content = new LinearLayout(c);
        playerContent = content;
        content.setOrientation(LinearLayout.VERTICAL);
        // The former invisible upper/lower "air walls" were ancestor clipping:
        // stage was unclipped, but its LinearLayout and playerFace were not.
        content.setClipChildren(false);
        content.setClipToPadding(false);
        content.setPadding(dp(20), dp(11), dp(20), dp(29));
        playerFace = new FrameLayout(c);
        playerFace.setBackgroundColor(Color.TRANSPARENT);
        playerFace.setClipChildren(false);
        playerFace.setClipToPadding(false);
        // Translucent, square-cornered surfaces let ONE app-wide starfield remain visible
        // behind both floating panels. Only the new perspective mode uses these skins.
        spacePlayerSurface = perspectiveSurface(true);
        // The parent owns the live starfield while idle. During rotation this opaque
        // starfield belongs to the foreground plane so the underlying queue cannot
        // bleed through its transparent areas (without modifying the global stars).
        rotatingPlayerStars = new StarfieldView(c);
        rotatingPlayerStars.setVisibility(INVISIBLE);
        playerFace.addView(rotatingPlayerStars, new FrameLayout.LayoutParams(-1, -1));
        playerFace.addView(content, new FrameLayout.LayoutParams(-1, -1));
        addView(playerFace, new FrameLayout.LayoutParams(-1, -1));

        FrameLayout header = new FrameLayout(c);
        TextView back = label("‹", 30f, 0xffc7d9f5, false);
        back.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        back.setContentDescription("退出私人电台");
        header.addView(back, new FrameLayout.LayoutParams(dp(52), dp(46), Gravity.START | Gravity.CENTER_VERTICAL));
        back.setOnClickListener(v -> {
            if (handleBack()) return;
            if (listener != null) listener.onExit();
        });
        TextView heading = label("私人电台", 13.5f, 0xffdce8fb, true);
        heading.setLetterSpacing(.14f);
        heading.setGravity(Gravity.CENTER);
        header.addView(heading, new FrameLayout.LayoutParams(dp(168), dp(46), Gravity.CENTER));
        position = label("", 11.7f, 0xffa4b5d1, false);
        position.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        header.addView(position, new FrameLayout.LayoutParams(dp(88), dp(46), Gravity.END | Gravity.CENTER_VERTICAL));
        content.addView(header, new LinearLayout.LayoutParams(-1, dp(50)));

        stage = new FrameLayout(c);
        stage.setClipChildren(false);
        stage.setClipToPadding(false);
        LinearLayout.LayoutParams stageLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        stageLp.topMargin = dp(12);
        content.addView(stage, stageLp);
        stage.setOnTouchListener((v, event) -> handleTouch(event, false));
        stage.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or_,ob) -> stage.post(this::ensureInitialCards));

        // Song metadata belongs BELOW the visual deck, like a dedicated player.
        title = label("正在发现下一首心动", 25f, Color.WHITE, true);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(-1, dp(40));
        titleLp.topMargin = dp(12);
        content.addView(title, titleLp);
        subtitle = label("根据你的收藏探索", 13.7f, 0xffacbbd7, false);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        content.addView(subtitle, new LinearLayout.LayoutParams(-1, dp(30)));

        // Only show a retry hint when discovery really stalls. Never expose routine preload chatter.
        status = label("", 10.8f, 0xffaec3de, false);
        status.setGravity(Gravity.CENTER);
        status.setSingleLine(true);
        status.setVisibility(GONE);
        status.setOnClickListener(v -> { if (!loading && listener != null) listener.onNeedMore(); });
        content.addView(status, new LinearLayout.LayoutParams(-1, dp(25)));

        // Favorite heart is separated from transport controls and hugs the trailing edge
        // just above the seekbar (matching the main player's favorite semantics).
        FrameLayout favorRow = new FrameLayout(c);
        // The transition selector belongs on the PLAYER ONLY. Its 44dp container,
        // 26dp line art, 43dp row and 20dp outer padding exactly mirror the heart.
        modeButton = iconControl(c, IconView.Type.LAYERS, 50, 0xffd2deee, false);
        modeButton.setContentDescription("选择私人电台页面切换动画");
        favorRow.addView(modeButton,
                new FrameLayout.LayoutParams(dp(54), dp(56), Gravity.START | Gravity.CENTER_VERTICAL));
        favoriteButton = iconControl(c, IconView.Type.HEART, 56, 0xffd2deee, false);
        favoriteIcon = (IconView)favoriteButton.getChildAt(0);
        favorRow.addView(favoriteButton,
                new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.END | Gravity.CENTER_VERTICAL));
        LinearLayout.LayoutParams favorLp = new LinearLayout.LayoutParams(-1, dp(56));
        favorLp.topMargin = dp(5);
        content.addView(favorRow, favorLp);

        LinearLayout timeline = new LinearLayout(c);
        timeline.setGravity(Gravity.CENTER_VERTICAL);
        elapsed = label("0:00", 11.2f, 0xff92a3bf, false);
        duration = label("0:00", 11.2f, 0xff92a3bf, false);
        timeline.addView(elapsed, new LinearLayout.LayoutParams(dp(42), dp(37)));
        seek = new SeekBar(c);
        seek.setMax(1000);
        seek.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x55778aa5));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, dp(37), 1f);
        timeline.addView(seek, slp);
        duration.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        timeline.addView(duration, new LinearLayout.LayoutParams(dp(42), dp(37)));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar b) { scrubbing = true; }
            @Override public void onStopTrackingTouch(SeekBar b) {
                scrubbing = false;
                if (listener != null && durationMs > 0)
                    listener.onSeek((long)(durationMs * (b.getProgress() / 1000d)));
            }
            @Override public void onProgressChanged(SeekBar b, int p, boolean fromUser) {
                if (fromUser && durationMs > 0)
                    elapsed.setText(formatTime((long)(durationMs * p / 1000d)));
            }
        });
        content.addView(timeline, new LinearLayout.LayoutParams(-1, dp(42)));

        // Three transport buttons are symmetric around the *screen center*.
        LinearLayout controls = new LinearLayout(c);
        controls.setGravity(Gravity.CENTER);
        // V119 visual refinement: compact, cover-tinted central disc and a
        // much larger morphing play/pause symbol; secondary art matches its weight.
        // Playback callbacks, cover tint and IconView morph internals are unchanged.
        previousButton = iconControl(c, IconView.Type.PREV, 70, 0xffebf2fd, false);
        playButton = iconControl(c, IconView.Type.PLAY, 66, 0xff102135, true);
        nextButton = iconControl(c, IconView.Type.NEXT, 70, 0xffebf2fd, false);
        playIcon = (IconView)playButton.getChildAt(0);
        controls.addView(previousButton, new LinearLayout.LayoutParams(dp(70), dp(96)));
        LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(dp(66), dp(66));
        playLp.leftMargin = dp(25);
        playLp.rightMargin = dp(25);
        controls.addView(playButton, playLp);
        controls.addView(nextButton, new LinearLayout.LayoutParams(dp(70), dp(96)));
        LinearLayout.LayoutParams ctlLp = new LinearLayout.LayoutParams(-1, dp(102));
        ctlLp.topMargin = dp(4);
        content.addView(controls, ctlLp);
        previousButton.setOnClickListener(v -> go(-1));
        nextButton.setOnClickListener(v -> go(1));
        playButton.setOnClickListener(v -> { if (listener != null) listener.onTogglePlayback(); });
        favoriteButton.setOnClickListener(v -> {
            if (listener != null && !tracks.isEmpty()) listener.onToggleFavorite(tracks.get(index));
        });
        modeButton.setOnClickListener(v -> showModePicker());
        // Static queue lives UNDER the rotating player. The full-bleed gradient
        // is drawn by MainActivity behind its safe-area view and system insets.
        discoveryFace = new FrameLayout(c);
        // One opaque full-height recommendation plane, not separate top/bottom strips.
        standardDiscoverySurface = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff0d2136, 0xff111c36, 0xff231738, 0xff100f1d});
        spaceDiscoverySurface = perspectiveSurface(false);
        discoveryFace.setBackground(standardDiscoverySurface);
        discoveryFace.setVisibility(INVISIBLE);
        discoveryFace.setClickable(true);
        discoveryFace.setClipChildren(false);
        LinearLayout discovery = new LinearLayout(c);
        discoveryContent = discovery;
        discovery.setPadding(dp(25), dp(21), dp(25), dp(23));
        discovery.setOrientation(LinearLayout.VERTICAL);
        discoveryFace.addView(discovery, new FrameLayout.LayoutParams(-1, -1));

        FrameLayout discoveryHeader = new FrameLayout(c);
        TextView closeDiscovery = label("‹", 30f, 0xffc7ddfb, false);
        closeDiscovery.setGravity(Gravity.CENTER_VERTICAL);
        closeDiscovery.setContentDescription("返回私人电台播放界面");
        closeDiscovery.setOnClickListener(v -> closeDiscovery());
        discoveryHeader.addView(closeDiscovery, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.START));
        // Only a small count remains. No hero title, marketing copy or usage
        // instructions: the recovered space belongs to the song list.
        discoveryCount = label("", 12f, 0xff9bb4d5, false);
        discoveryCount.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        discoveryHeader.addView(discoveryCount,
                new FrameLayout.LayoutParams(dp(160), dp(48), Gravity.END | Gravity.CENTER_VERTICAL));
        discovery.addView(discoveryHeader, new LinearLayout.LayoutParams(-1, dp(52)));
        View dividingLine = new View(c);
        dividingLine.setBackgroundColor(0x3c93b1d9);
        LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(-1, dp(1));
        dividerLp.bottomMargin = dp(10);
        discovery.addView(dividingLine, dividerLp);

        discoveryScroll = new ScrollView(c);
        discoveryScroll.setFillViewport(true);
        discoveryScroll.setVerticalScrollBarEnabled(false);
        discoveryScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        discoveryRows = new LinearLayout(c);
        discoveryRows.setOrientation(LinearLayout.VERTICAL);
        discoveryRows.setPadding(0, dp(2), 0, dp(20));
        discoveryScroll.addView(discoveryRows, new ScrollView.LayoutParams(-1, -2));
        discovery.addView(discoveryScroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        discoveryScroll.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) listDownY = event.getY();
            else if (event.getActionMasked() == MotionEvent.ACTION_UP
                    && event.getY() - listDownY > dp(74) && discoveryScroll.getScrollY() <= dp(3))
                askForMore(true); // deliberate downward pull on the recommendations list
            return false; // retain native inertia and vertical scroll
        });
        discoveryScroll.setOnScrollChangeListener((v, sx, sy, osx, osy) -> {
            if (sy > osy && sy >= discoveryRows.getHeight() - discoveryScroll.getHeight() - dp(130))
                askForMore(false);
        });
        discoveryFooter = new LinearLayout(c);
        discoveryFooter.setGravity(Gravity.CENTER);
        discoveryFooter.setOrientation(LinearLayout.HORIZONTAL);
        discoveryLoadingGlyph = new LifecycleStatusView(c, 0xff8dcfff);
        discoveryLoadingGlyph.setAccessibilityLabel("私人电台发现歌曲");
        discoveryFooter.addView(discoveryLoadingGlyph,
                new LinearLayout.LayoutParams(dp(22), dp(22)));
        discoveryLoadingText = label("", 11f, 0xff9ab5d7, false);
        LinearLayout.LayoutParams loadingTextLp = new LinearLayout.LayoutParams(-2, dp(30));
        loadingTextLp.leftMargin = dp(10);
        discoveryFooter.addView(discoveryLoadingText, loadingTextLp);
        discovery.addView(discoveryFooter, new LinearLayout.LayoutParams(-1, dp(34)));
        discoveryFooter.setVisibility(GONE);  // no persistent explanatory footer
        addView(discoveryFace, 0, new FrameLayout.LayoutParams(-1, -1));
        // No modal is attached to the app-wide overlays. The bottom sheet stays
        // private to this full-height radio view and cannot affect other panels.
        modeOverlay = new FrameLayout(c);
        modeOverlay.setVisibility(GONE);
        modeOverlay.setClickable(true);
        modeOverlay.setFocusable(true);
        modeOverlay.setBackgroundColor(0x9a030916);
        modeOverlay.setOnClickListener(v -> hideModePicker());
        modeSheet = new FrameLayout(c);
        modeSheet.setClickable(true);
        modeSheet.setOnClickListener(v -> { /* absorb background taps inside the sheet */ });
        FrameLayout.LayoutParams sheetLp = new FrameLayout.LayoutParams(
                -1, dp(492), Gravity.BOTTOM);
        sheetLp.leftMargin = dp(12);
        sheetLp.rightMargin = dp(12);
        sheetLp.bottomMargin = dp(12);
        modeOverlay.addView(modeSheet, sheetLp);
        addView(modeOverlay, new FrameLayout.LayoutParams(-1, -1));
        applyTransitionSurfaces();
        // Insertion at index zero keeps the queue permanently UNDER playerFace.
        // Kick the temporary starfield into a visibility-change callback AFTER
        // attachment so its sensor/render loop is stopped while idle.
        post(() -> {
            setFaceProgress(0f);
            ensureInitialCards();
        });
        applyCoverAccent(0xffcce4fa);
        updateText();
    }

    /** V115: reserve safe-area space INSIDE the radio, so BOTH 3D faces span the root height. */
    public void setSystemInsets(int top, int bottom) {
        playerContent.setPadding(dp(20), dp(11)+Math.max(0,top), dp(20), dp(29)+Math.max(0,bottom));
        discoveryContent.setPadding(dp(25), dp(21)+Math.max(0,top), dp(25), dp(23)+Math.max(0,bottom));
        FrameLayout.LayoutParams sheetLp = (FrameLayout.LayoutParams) modeSheet.getLayoutParams();
        if (sheetLp != null) {
            sheetLp.bottomMargin = dp(12) + Math.max(0, bottom);
            modeSheet.setLayoutParams(sheetLp);
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        // A track list may have been bound BEFORE the stage had non-zero dimensions.
        stage.post(this::ensureInitialCards);
    }

    /** Initial card appearance is independent of touches and album-art network latency. */
    private void ensureInitialCards() {
        if (tracks.isEmpty() || stage.getWidth() <= 0 || stage.getHeight() <= 0) return;
        if (!cards.containsKey(index)) layoutCards(false);
        FrameLayout front = cards.get(index);
        if (front == null || initialDeckPresented) return;
        initialDeckPresented = true;
        int generation = initialDeckGeneration;
        if (SpringMotion.isReducedMotion()) return;
        // The existing cover view is drawn first with a controlled lift-in,
        // rather than requiring the first tap/swipe to call layoutCards().
        front.animate().cancel();
        front.setAlpha(0f);
        front.setScaleX(.94f);
        front.setScaleY(.94f);
        front.setTranslationY(dp(26));
        stage.post(() -> {
            if (generation != initialDeckGeneration || cards.get(index) != front) return;
            front.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                    .setDuration(520L).setInterpolator(SpringMotion.SOFT).start();
        });
    }

    // ---- V115 full-height layered cover reveal. ----
    private static float clamp01(float f) { return Math.max(0f, Math.min(1f, f)); }

    private void setFaceProgress(float amount) {
        faceProgress = clamp01(amount);
        boolean open = faceProgress > .001f;
        boolean finished = faceProgress >= .999f;
        // Before touching either child, expose the opaque backdrop across the
        // WHOLE Activity root (including the safe-area gaps above and below).
        if (listener != null) listener.onDiscoveryProgress(
                (transitionMode == MODE_SPACE || transitionMode == MODE_DEEP_CUBE || transitionMode == MODE_BOX_HINGE) ? 0f : faceProgress);
        if (SpringMotion.isReducedMotion()) {
            boolean reveal = faceProgress >= .5f;
            discoveryFace.setVisibility(reveal ? VISIBLE : INVISIBLE);
            playerFace.setVisibility(reveal ? INVISIBLE : VISIBLE);
            rotatingPlayerStars.setVisibility(INVISIBLE);
            resetPerspectiveTransforms();
            playerFace.setRotationY(0f);
            discoveryFace.setRotationY(0f);
            playerFace.setAlpha(1f);
            discoveryFace.setAlpha(1f);
            return;
        }
        discoveryFace.setVisibility(open ? VISIBLE : INVISIBLE);
        playerFace.setVisibility(finished ? INVISIBLE : VISIBLE);
        discoveryFace.setAlpha(1f);
        playerFace.setAlpha(1f);
        // In space mode stars belong ONLY to appRoot; never rotate a second sky.
        rotatingPlayerStars.setVisibility(
                transitionMode != MODE_SPACE && transitionMode != MODE_DEEP_CUBE
                        && transitionMode != MODE_BOX_HINGE && open && !finished ? VISIBLE : INVISIBLE);
        if (transitionMode == MODE_SPACE) {
            applySpacePerspective(faceProgress);
            return;
        }
        if (transitionMode == MODE_DEEP_CUBE) {
            // V118 original geometry restored WITHOUT editing its drawing algorithm.
            applyDeepCubePerspective(faceProgress);
            return;
        }
        if (transitionMode == MODE_BOX_HINGE) {
            applyBoxHingePerspective(faceProgress);
            return;
        }
        // Legacy options retain their exact original rotations and layer order.
        resetPerspectiveTransforms();
        final float middleY = Math.max(1f, getHeight()) * .5f;
        playerFace.setPivotX(0f);
        playerFace.setPivotY(middleY);
        playerFace.setCameraDistance(dp(5100));
        if (transitionMode == MODE_CUBE) {
            // V113's real adjacent-face perspective, without its mid-gesture
            // bringToFront() swap. The player stays physically in front while
            // the second wall rotates into view behind the receding player.
            discoveryFace.setPivotX(0f);
            discoveryFace.setPivotY(middleY);
            discoveryFace.setCameraDistance(dp(5100));
            discoveryFace.setRotationY(89.9f * (1f - faceProgress));
            playerFace.setRotationY(-89.9f * faceProgress);
        } else {
            // V115 fixed back wall: foreground player swings away to reveal it.
            discoveryFace.setRotationY(0f);
            playerFace.setRotationY(89.9f * faceProgress);
        }
    }

    /**
     * V117: two independent rectangular surfaces in the same stationary starfield.
     * Their pivots, opposite perspective angles and staggered horizontal positions
     * are continuous functions of gesture progress (no midpoint z-order swap).
     * Only the foreground content planes move; the appRoot starfield NEVER moves.
     */
    private void applySpacePerspective(float progress) {
        final float p = clamp01(progress);
        final float width = Math.max(1f, getWidth());
        final float middleY = Math.max(1f, getHeight()) * .5f;
        playerFace.setPivotX(width * .5f);
        playerFace.setPivotY(middleY);
        discoveryFace.setPivotX(width * .5f);
        discoveryFace.setPivotY(middleY);
        playerFace.setCameraDistance(dp(1250));
        discoveryFace.setCameraDistance(dp(1250));
        playerFace.setRotationY(-73f * p);
        discoveryFace.setRotationY(73f * (1f - p));
        // Clear visual separation at the halfway frame: outgoing player on the
        // right, incoming queue on the left, with the fixed stars between them.
        playerFace.setTranslationX(width * .75f * p);
        discoveryFace.setTranslationX(-width * .75f * (1f - p));
        float playerScale = 1f - .10f * p;
        playerFace.setScaleX(playerScale);
        playerFace.setScaleY(playerScale);
        float queueScale = .90f + .10f * p;
        discoveryFace.setScaleX(queueScale);
        discoveryFace.setScaleY(queueScale);
    }

    /**
     * V119: a TRUE adjoining two-face perspective hinge instead of two full-size
     * panels projected over the same half-plane. The hinge travels smoothly from
     * x=0 to x=width. The incoming queue is attached by its RIGHT edge, so at
     * mid-gesture the queue occupies the left side while the album is visible on
     * the right. This fixes the giant foreground album masking the entire queue.
     *
     * Crucially the draw order NEVER changes (no bringToFront / Z swap), and
     * the one activity-wide starfield remains still beneath BOTH moving faces.
     */
    private void applyDeepCubePerspective(float amount) {
        final float p = clamp01(amount);
        final float middleY = Math.max(1f, getHeight()) * .5f;
        resetPerspectiveTransforms();
        playerFace.setPivotX(0f);
        discoveryFace.setPivotX(0f);
        playerFace.setPivotY(middleY);
        discoveryFace.setPivotY(middleY);
        // Match V113's 2200dp depth, unlike the shallower 5100dp legacy cube.
        playerFace.setCameraDistance(dp(2200));
        discoveryFace.setCameraDistance(dp(2200));
        playerFace.setRotationY(-89.9f * p);
        discoveryFace.setRotationY(89.9f * (1f - p));
        // Visibility is handled continuously by setFaceProgress. No parent or
        // child draw order changes, no translationZ swap, and no reparenting.
    }

    private void applyBoxHingePerspective(float amount) {
        final float p = clamp01(amount);
        final float width = Math.max(1f, getWidth());
        final float middleY = Math.max(1f, getHeight()) * .5f;
        resetPerspectiveTransforms();
        // Both transforms share the exact same moving screen-space hinge:
        // player: pivot(0) + width*p == queue: pivot(width) - width*(1-p).
        playerFace.setPivotX(0f);
        discoveryFace.setPivotX(width);
        playerFace.setPivotY(middleY);
        discoveryFace.setPivotY(middleY);
        // V113 2200dp magnified the foreground severely on some tall devices.
        // Use a calmer but still expressive perspective depth for both faces.
        playerFace.setCameraDistance(dp(3900));
        discoveryFace.setCameraDistance(dp(3900));
        playerFace.setTranslationX(width * p);
        discoveryFace.setTranslationX(-width * (1f - p));
        playerFace.setRotationY(-89.9f * p);
        discoveryFace.setRotationY(89.9f * (1f - p));
        // Fixed sibling order, exact hinge alignment and continuous movement;
        // no halfway popup or hard opacity switch is necessary.
    }

    /** Prevent transforms from one mode leaking into either V113 or V115. */
    private void resetPerspectiveTransforms() {
        playerFace.setTranslationX(0f);
        discoveryFace.setTranslationX(0f);
        playerFace.setScaleX(1f);
        playerFace.setScaleY(1f);
        discoveryFace.setScaleX(1f);
        discoveryFace.setScaleY(1f);
    }

    private GradientDrawable perspectiveSurface(boolean player) {
        GradientDrawable surface = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, player
                ? new int[]{0x69091628, 0x64111830, 0x720d1122}
                : new int[]{0xd30b2138, 0xd21a1e3c, 0xdd24172d});
        surface.setCornerRadius(dp(2)); // two straight-edged, independent canvases
        surface.setStroke(dp(1), player ? 0x334d7597 : 0x447a9dc5);
        return surface;
    }

    private void applyTransitionSurfaces() {
        boolean space = transitionMode == MODE_SPACE;
        playerFace.setBackground(space ? spacePlayerSurface : null);
        discoveryFace.setBackground(space ? spaceDiscoverySurface : standardDiscoverySurface);
    }

    private void animateDiscovery(boolean open) {
        if (faceAnimator != null) faceAnimator.cancel();
        final float target = open ? 1f : 0f;
        if (open) { discoveryRowsReady = true; renderDiscoveryRows(false); }
        if (Math.abs(faceProgress - target) < .001f) { setFaceProgress(target); return; }
        faceAnimator = ValueAnimator.ofFloat(faceProgress, target);
        faceAnimator.setDuration(SpringMotion.isReducedMotion() ? 115L :
                Math.max(190L, (long)(410L * Math.abs(faceProgress-target))));
        faceAnimator.setInterpolator(SpringMotion.TAB_PAGE);
        faceAnimator.addUpdateListener(a -> setFaceProgress((float)a.getAnimatedValue()));
        faceAnimator.start();
        if (open && !SpringMotion.isReducedMotion()) cascadeDiscoveryRows();
    }

    private void closeDiscovery() { animateDiscovery(false); }

    /** Radio-local, compact animated selection sheet. Reuses the existing motion grammar. */
    private void showModePicker() {
        if (modeOverlay.getVisibility() == VISIBLE && !modeSheetClosing) return;
        if (modeSheetAnimator != null) { modeSheetAnimator.cancel(); modeSheetAnimator = null; }
        modeSheetClosing = false;
        modeSheet.removeAllViews();
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff213452, 0xff171d36, 0xff241b3d});
        bg.setCornerRadius(dp(27));
        bg.setStroke(dp(1), 0x557fadd4);
        modeSheet.setBackground(bg);
        LinearLayout body = new LinearLayout(getContext());
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(17), dp(10), dp(17), dp(14));
        modeSheet.addView(body, new FrameLayout.LayoutParams(-1, -1));
        View handle = new View(getContext());
        handle.setBackground(Ui.round(0x88b0c3ed, 3, getContext()));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(37), dp(4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = dp(13);
        body.addView(handle, hlp);
        TextView title = label("切换动画", 16.5f, 0xfff3f7ff, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, dp(32));
        tlp.bottomMargin = dp(6);
        body.addView(title, tlp);
        body.addView(modeChoice("前景翻开", "播放页翻开，露出下层队列", MODE_REVEAL),
                new LinearLayout.LayoutParams(-1, dp(70)));
        LinearLayout.LayoutParams cubeLp = new LinearLayout.LayoutParams(-1, dp(70));
        cubeLp.topMargin = dp(8);
        body.addView(modeChoice("双面立方体", "两页以 90° 相邻视角旋转", MODE_CUBE), cubeLp);
        LinearLayout.LayoutParams spaceLp = new LinearLayout.LayoutParams(-1, dp(70));
        spaceLp.topMargin = dp(8);
        body.addView(modeChoice("透视式空间转场", "共享星空 · 双页面悬浮交接", MODE_SPACE), spaceLp);
        LinearLayout.LayoutParams deepCubeLp = new LinearLayout.LayoutParams(-1, dp(70));
        deepCubeLp.topMargin = dp(8);
        body.addView(modeChoice("深景双面透视", "V118 原版 · 2200dp 强透视 · 默认", MODE_DEEP_CUBE), deepCubeLp);
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(-1, dp(70));
        boxLp.topMargin = dp(8);
        body.addView(modeChoice("方盒内切换", "V119 连续铰链 · 两页共同展开", MODE_BOX_HINGE), boxLp);
        modeOverlay.setVisibility(VISIBLE);
        modeOverlay.setAlpha(0f);
        modeSheet.setTranslationY(dp(72));
        modeSheet.setScaleY(.87f);
        modeSheet.setScaleX(.99f);
        modeSheet.setPivotY(dp(492));
        modeOverlay.animate().cancel();
        modeOverlay.animate().alpha(1f)
                .setDuration(SpringMotion.sheetDuration()).start();
        modeSheetAnimator = ValueAnimator.ofFloat(0f, 1f);
        modeSheetAnimator.setDuration(SpringMotion.bottomSheetRevealDuration());
        modeSheetAnimator.addUpdateListener(a -> {
            float t = (Float)a.getAnimatedValue();
            float reveal = SpringMotion.bottomSheetRevealProgress(t);
            modeSheet.setTranslationY(dp(72) * (1f - reveal));
            modeSheet.setScaleY(.87f + .13f * reveal);
            modeSheet.setScaleX(.99f + .01f * reveal);
        });
        modeSheetAnimator.start();
    }

    private View modeChoice(String heading, String description, int mode) {
        FrameLayout row = new FrameLayout(getContext());
        row.setBackground(Ui.round(mode == transitionMode ? 0x443d6286 : 0x3420273f, 17, getContext()));
        LinearLayout texts = new LinearLayout(getContext());
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = label(heading, 14.3f, 0xfff3f8ff, true);
        texts.addView(name, new LinearLayout.LayoutParams(-1, dp(29)));
        TextView detail = label(description, 11.5f, 0xffa4b8d7, false);
        texts.addView(detail, new LinearLayout.LayoutParams(-1, dp(23)));
        FrameLayout.LayoutParams words = new FrameLayout.LayoutParams(-1, -1);
        words.leftMargin = dp(17);
        words.rightMargin = dp(51);
        row.addView(texts, words);
        if (mode == transitionMode) {
            IconView selected = new IconView(getContext(), IconView.Type.SPARK, 0xff9bd3ff);
            FrameLayout.LayoutParams check = new FrameLayout.LayoutParams(dp(24),dp(24),Gravity.RIGHT|Gravity.CENTER_VERTICAL);
            check.rightMargin = dp(17);
            row.addView(selected,check);
        }
        row.setOnClickListener(v -> {
            if (transitionMode != mode) {
                transitionMode = mode;
                getContext().getSharedPreferences(MODE_PREFS, Context.MODE_PRIVATE)
                        .edit().putInt(MODE_KEY, mode).apply();
                applyTransitionSurfaces();
                setFaceProgress(faceProgress);
            }
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            hideModePicker();
        });
        return row;
    }

    private void hideModePicker() {
        if (modeOverlay.getVisibility() != VISIBLE || modeSheetClosing) return;
        modeSheetClosing = true;
        if (modeSheetAnimator != null) modeSheetAnimator.cancel();
        modeSheet.animate().cancel();
        modeOverlay.animate().cancel();
        modeOverlay.animate().alpha(0f).setDuration(SpringMotion.sheetDuration())
                .withEndAction(() -> {
                    modeOverlay.setVisibility(GONE);
                    modeSheetClosing = false;
                    modeSheet.setTranslationY(0f);
                    modeSheet.setScaleX(1f);
                    modeSheet.setScaleY(1f);
                }).start();
        modeSheet.animate().translationY(dp(54)).scaleY(.90f)
                .setInterpolator(SpringMotion.TAB_PAGE)
                .setDuration(SpringMotion.sheetDuration()).start();
    }

    public boolean handleBack() {
        if (modeOverlay.getVisibility() == VISIBLE) {
            hideModePicker();
            return true;
        }
        if (faceProgress > .01f || (faceAnimator != null && faceAnimator.isRunning() && discoveryFace.getVisibility()==VISIBLE)) {
            closeDiscovery();
            return true;
        }
        CardLyrics current = cardLyrics.get(index);
        if (current != null && current.flip.isFlipping()) {
            int saved = index;
            postDelayed(() -> {
                if (saved == index && current.flip.isLyricsVisible() && !current.flip.isFlipping()) flipCard(saved);
            }, 410L);
            return true;
        }
        if (current != null && current.flip.isLyricsVisible()) {
            flipCard(index);
            return true;
        }
        return false;
    }

    @Override public boolean dispatchTouchEvent(MotionEvent ev) {
        if (modeOverlay.getVisibility() == VISIBLE) return super.dispatchTouchEvent(ev);
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            gestureDownX = ev.getX(); gestureDownY = ev.getY();
            gestureDownAt = android.os.SystemClock.uptimeMillis();
            horizontalGesture = false;
            gestureInitiallyOpened = faceProgress >= .5f;
            // V119: the left half of non-card content (including the large song
            // title/artist/lyric area) opens discovery. Card gestures keep priority.
            // Keep native buttons, seekbar and scrolling available on simple taps.
            eligibleHorizontalGesture = gestureInitiallyOpened
                    || (gestureDownX <= getWidth() * .50f && !downOnCurrentCard(ev));
        } else if (action == MotionEvent.ACTION_MOVE && eligibleHorizontalGesture) {
            float dx = ev.getX() - gestureDownX;
            float dy = ev.getY() - gestureDownY;
            if (!horizontalGesture && Math.abs(dx) > dp(20) && Math.abs(dx) > Math.abs(dy)*1.30f
                    && (gestureInitiallyOpened ? dx < 0f : dx > 0f)) {
                horizontalGesture = true;
                // Populate the incoming face before the first finger-driven rotation frame.
                if (!gestureInitiallyOpened) {
                    discoveryRowsReady = true;
                    renderDiscoveryRows(false);
                }
                // Cancel the child cover/scroll gesture before taking ownership of the cube transition.
                MotionEvent cancel = MotionEvent.obtain(ev);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                if (faceAnimator != null) faceAnimator.cancel();
            }
            if (horizontalGesture) {
                float distance = Math.max(dp(150), getWidth() * .62f);
                float base = gestureInitiallyOpened ? 1f : 0f;
                setFaceProgress(base + dx/distance);
                return true;
            }
        } else if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && horizontalGesture) {
            float dx = ev.getX() - gestureDownX;
            long elapsed = Math.max(1L, android.os.SystemClock.uptimeMillis() - gestureDownAt);
            boolean opening = dx > 0;
            boolean commit = Math.abs(dx) > getWidth() * .16f || Math.abs(dx)*1000/elapsed > dp(650);
            animateDiscovery(commit ? opening : gestureInitiallyOpened);
            horizontalGesture = false;
            return true;
        }
        return super.dispatchTouchEvent(ev);
    }

    /** The hit region follows the card's actual translated/scaled screen bounds. */
    private boolean downOnCurrentCard(MotionEvent event) {
        View front = cards.get(index);
        if (front == null || front.getWidth() <= 0 || front.getHeight() <= 0) return false;
        int[] pos = new int[2];
        front.getLocationOnScreen(pos);
        float x = event.getRawX(), y = event.getRawY();
        return x >= pos[0] && x <= pos[0] + front.getWidth()
                && y >= pos[1] && y <= pos[1] + front.getHeight();
    }

    private void askForMore(boolean fromPull) {
        if (loading || listener == null) return;
        if (!fromPull && requestedAtSize == tracks.size()) return;
        requestedAtSize = tracks.size();
        listener.onNeedMore();
    }

    private void renderDiscoveryRows(boolean animate) {
        if (!discoveryRowsReady && faceProgress < .01f && discoveryFace.getVisibility()!=VISIBLE) {
            // Called before first opening only by setTracks; defer expensive cover loading.
            return;
        }
        if (shownRowsSize == tracks.size() && !animate) {
            updateDiscoveryHighlight(); return;
        }
        shownRowsSize = tracks.size();
        discoveryRows.removeAllViews();
        final int first = Math.max(0, tracks.size()-32);
        discoveryCount.setText(tracks.isEmpty() ? "0 首" : tracks.size() + " 首");
        if (tracks.isEmpty()) {
            TextView waiting = label("从你的收藏与听歌偏好继续发现…", 13f, 0xff9badc8, false);
            waiting.setGravity(Gravity.CENTER);
            discoveryRows.addView(waiting, new LinearLayout.LayoutParams(-1, dp(145)));
            return;
        }
        for (int i=first; i<tracks.size(); i++) {
            final int songIndex = i;
            Song song = tracks.get(i);
            FrameLayout cell = new FrameLayout(getContext());
            cell.setTag(i);
            if (i == index) cell.setBackground(Ui.round(0x37486799, 16, getContext()));
            else cell.setBackground(Ui.round(0x22191f33, 16, getContext()));
            cell.setContentDescription("播放" + song.title + "，" + song.artist);
            ImageView thumb = new ImageView(getContext());
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setBackground(Ui.round(0xff20283b, 10, getContext()));
            thumb.setClipToOutline(true);
            FrameLayout.LayoutParams imageLp = new FrameLayout.LayoutParams(dp(54), dp(54), Gravity.START|Gravity.CENTER_VERTICAL);
            imageLp.leftMargin = dp(11);
            cell.addView(thumb, imageLp);
            if (song.coverUrl != null && !song.coverUrl.isEmpty()) ImageLoader.load(song.coverUrl, thumb, null);
            LinearLayout texts = new LinearLayout(getContext());
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = label(song.title, 14.3f, 0xfff6f9ff, true);
            name.setSingleLine(true);name.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(name, new LinearLayout.LayoutParams(-1,dp(25)));
            TextView artist = label(song.artist, 11.8f, 0xff99abc8, false);
            artist.setSingleLine(true);artist.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(artist, new LinearLayout.LayoutParams(-1,dp(23)));
            FrameLayout.LayoutParams textLp = new FrameLayout.LayoutParams(-1, dp(65), Gravity.CENTER_VERTICAL);
            textLp.leftMargin = dp(77);textLp.rightMargin=dp(12);
            cell.addView(texts,textLp);
            cell.setOnClickListener(v -> { jumpFromDiscovery(songIndex); });
            LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(-1,dp(76));
            cellLp.bottomMargin=dp(8);
            discoveryRows.addView(cell,cellLp);
            if (animate) { cell.setAlpha(0f); cell.setTranslationY(dp(15)); }
        }
    }

    private void updateDiscoveryHighlight() {
        for (int i=0; i<discoveryRows.getChildCount(); i++) {
            View row = discoveryRows.getChildAt(i);
            if (!(row.getTag() instanceof Integer)) continue;
            int pos = (Integer)row.getTag();
            row.setBackground(Ui.round(pos==index?0x37486799:0x22191f33,16,getContext()));
        }
    }

    private void cascadeDiscoveryRows() {
        discoveryRows.post(() -> {
            if (faceProgress < .01f && (faceAnimator==null || !faceAnimator.isRunning())) return;
            for (int i=0; i<discoveryRows.getChildCount(); i++) {
                View item=discoveryRows.getChildAt(i);
                if (i<12) {
                    item.setAlpha(0f); item.setTranslationY(dp(10));
                    item.animate().alpha(1f).translationY(0f)
                            .setStartDelay(i*24L).setDuration(245L)
                            .setInterpolator(SpringMotion.TAB_PAGE).start();
                } else { item.setAlpha(1f); item.setTranslationY(0f); }
            }
        });
    }

    private void jumpFromDiscovery(int target) {
        if (target < 0 || target >= tracks.size()) return;
        if (target != index) {
            ++motionGeneration;outgoingTrackIndex=-1;
            for (View card:cards.values())card.animate().cancel();
            index=target;
            layoutCards(false);
            updateText();updateCoverAccentForSelected();
            durationMs=tracks.get(index).durationMs;progressMs=0;
            seek.setProgress(0);
            elapsed.setText("0:00");duration.setText(formatTime(durationMs));
            if(listener!=null)listener.onPositionChanged(index);
        }
        updateDiscoveryHighlight();
        closeDiscovery();
    }

    private void applyCoverAccent(int raw) {
        int vibrant = Ui.mix(raw, Color.WHITE, .31f);
        if (vibrant == coverAccent) return;
        coverAccent = vibrant;
        playButton.setBackground(Ui.primaryFill(coverAccent, 33, getContext()));
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(coverAccent));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(coverAccent));
        seek.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.mix(coverAccent, 0xff212a3b, .76f)));
        for (CardLyrics holder : cardLyrics.values()) {
            for (LyricLineView line : holder.rows)
                line.setGradientColors(Ui.mix(coverAccent, Color.WHITE, .45f), coverAccent);
        }
    }

    private void updateCoverAccentForSelected() {
        if (tracks.isEmpty()) return;
        android.graphics.Bitmap bmp = ImageLoader.peek(tracks.get(index).coverUrl);
        if (bmp != null) applyCoverAccent(ImageLoader.accent(bmp));
        else applyCoverAccent(0xffcce4fa);
    }

    private static final class CardLyrics {
        final Song song;
        final ArtworkFlipView flip;
        final LyricGestureScrollView scroll;
        final LinearLayout linesBox;
        final List<LyricLine> lyrics = new ArrayList<>();
        final List<LyricLineView> rows = new ArrayList<>();
        boolean requested;
        boolean userDragging;
        long manualUntil;
        int highlighted = -1;
        CardLyrics(Song song, ArtworkFlipView flip, LyricGestureScrollView scroll, LinearLayout box) {
            this.song = song; this.flip = flip; this.scroll = scroll; this.linesBox = box;
        }
    }

    private void flipCard(int cardIndex) {
        CardLyrics card = cardLyrics.get(cardIndex);
        if (card == null || cardIndex != index || card.flip.isFlipping()) return;
        boolean open = !card.flip.isLyricsVisible();
        card.flip.showLyrics(open); // reuse the same 3D artwork transform as Now Playing
        if (open && !card.requested) {
            card.requested = true;
            card.linesBox.removeAllViews();
            TextView waiting = label("歌词加载中…", 13, 0xffb5c6df, false);
            waiting.setGravity(Gravity.CENTER);
            card.linesBox.addView(waiting, new LinearLayout.LayoutParams(-1, dp(148)));
            if (listener != null) listener.onLyricsRequested(card.song, (lines, message) -> {
                CardLyrics active = cardLyrics.get(cardIndex);
                if (active != card || !active.song.key().equals(card.song.key())) return;
                installLyrics(card, lines, message);
            });
        }
    }

    private void installLyrics(CardLyrics card, List<LyricLine> loaded, String message) {
        card.linesBox.removeAllViews();
        card.lyrics.clear(); card.rows.clear();
        if (loaded != null) card.lyrics.addAll(loaded);
        if (card.lyrics.isEmpty()) {
            TextView empty = label(message == null || message.isEmpty() ? "暂无歌词" : message,
                    12.5f, 0xffafbfdb, false);
            empty.setGravity(Gravity.CENTER);
            card.linesBox.addView(empty, new LinearLayout.LayoutParams(-1, dp(150)));
            return;
        }
        for (int i = 0; i < card.lyrics.size(); i++) {
            final LyricLine word = card.lyrics.get(i);
            LyricLineView row = new LyricLineView(getContext());
            row.setText(word.text);
            row.setPadding(dp(7), dp(10), dp(7), dp(10));
            row.setGradientColors(Ui.mix(coverAccent, Color.WHITE, .45f), coverAccent);
            row.setOnClickListener(v -> {
                if (listener != null && index < tracks.size()
                        && tracks.get(index).key().equals(card.song.key())) listener.onLyricSeek(card.song, word.timeMs);
                card.manualUntil = 0L;
                card.scroll.post(() -> syncLyricCard(card, word.timeMs));
            });
            card.rows.add(row);
            card.linesBox.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        syncLyricCard(card, progressMs);
    }

    private void syncLyricCard(CardLyrics card, long positionMs) {
        if (card == null || card.lyrics.isEmpty()) return;
        int current = com.xingyu.music.data.LyricParser.activeIndex(card.lyrics, positionMs);
        boolean changed = current != card.highlighted;
        card.highlighted = current;
        for (int n = 0; n < card.rows.size(); n++) {
            LyricLineView row = card.rows.get(n);
            row.setActiveLine(n == current);
            row.setFocusDistance(Math.abs(n - current));
            if (n == current) {
                long end = n + 1 < card.lyrics.size() ? card.lyrics.get(n+1).timeMs : positionMs + 3000;
                row.setKaraokeProgress(com.xingyu.music.data.LyricParser.characterProgress(card.lyrics.get(n), positionMs, end));
            }
        }
        if (!changed || current < 0 || card.userDragging ||
                android.os.SystemClock.uptimeMillis() < card.manualUntil) return;
        final View row = card.rows.get(current);
        card.scroll.post(() -> {
            if (row.getParent() == null || card.userDragging) return;
            int target = Math.max(0, row.getTop() - card.scroll.getHeight()/2 + row.getHeight()/2);
            card.scroll.smoothScrollTo(0, target);
        });
    }

    private void seekLyricAtCenter(CardLyrics card) {
        if (card.lyrics.isEmpty() || card.rows.isEmpty()) return;
        int center = card.scroll.getScrollY() + card.scroll.getHeight()/2;
        int best = 0; int distance = Integer.MAX_VALUE;
        for (int n = 0; n < card.rows.size(); n++) {
            View line = card.rows.get(n);
            int d = Math.abs((line.getTop() + line.getBottom())/2 - center);
            if (d < distance) { distance = d; best = n; }
        }
        if (index < tracks.size() && tracks.get(index).key().equals(card.song.key()) && listener != null)
            listener.onLyricSeek(card.song, card.lyrics.get(best).timeMs);
        card.manualUntil = android.os.SystemClock.uptimeMillis() + 1700L;
    }

    private FrameLayout iconControl(Context c,IconView.Type type,int size,int color,boolean prominent){
        FrameLayout host=new FrameLayout(c);
        IconView icon=new IconView(c,type,color);
        icon.setIconColor(color);
        // Size previously had no effect: artwork was hard-coded to 26/33dp.
        // Radio-only sizing keeps every other IconView and the main player intact.
        // Drawn symbol sizes, not merely click targets: center 57dp inside a
        // 66dp circular disc; PREV/NEXT 52dp; HEART 42dp. Underlying IconView
        // shape morph and favorite-state fill behavior are left untouched.
        final float artRatio = prominent ? .86f
                : (type == IconView.Type.PREV || type == IconView.Type.NEXT ? .75f
                : type == IconView.Type.HEART ? .75f : .60f);
        final int artworkDp = Math.round(size * artRatio);
        host.addView(icon,new FrameLayout.LayoutParams(dp(artworkDp),dp(artworkDp),Gravity.CENTER));
        if(prominent){
            GradientDrawable shape=new GradientDrawable();shape.setColor(0xffcce4fa);
            shape.setCornerRadius(dp(33));host.setBackground(shape);
        }
        host.setContentDescription(type==IconView.Type.PREV?"上一首":type==IconView.Type.NEXT?"下一首":
                type==IconView.Type.HEART?"收藏歌曲":"播放或暂停");
        return host;
    }
    private String formatTime(long ms){
        long seconds=Math.max(0,ms/1000);
        return (seconds/60)+":"+(seconds%60<10?"0":"")+(seconds%60);
    }
    public void updatePlayback(PlaybackSnapshot snap){
        if(snap==null||tracks.isEmpty())return;
        Song selected=tracks.get(index);
        boolean selectedPlaying=snap.song!=null && selected.key().equals(snap.song.key());
        playing=selectedPlaying && snap.playing;
        playIcon.setPlaybackState(playing,true);
        if(selectedPlaying) syncLyricCard(cardLyrics.get(index), snap.positionMs);
        if(!scrubbing){
            durationMs=selectedPlaying?snap.durationMs:selected.durationMs;
            progressMs=selectedPlaying?snap.positionMs:0;
            seek.setProgress(durationMs<=0?0:(int)Math.min(1000,(progressMs*1000)/durationMs));
            elapsed.setText(formatTime(progressMs));duration.setText(formatTime(durationMs));
        }
    }
    public void setFavorite(boolean isFavorite){
        favoriteIcon.setIconColor(isFavorite?0xffff6688:0xffc9d6ed);
        favoriteIcon.setFavoriteState(isFavorite,true);
    }
    private int dp(float val){return Ui.dp(getContext(),val);}
    private TextView label(String s,float z,int col,boolean bold){
        TextView t=Ui.text(getContext(),s,z,col,bold);t.setIncludeFontPadding(false);return t;
    }
    public void setListener(Listener l){listener=l;}
    public int currentIndex(){return index;}
    public List<Song> tracksSnapshot(){return new ArrayList<>(tracks);}
    public void setTracks(List<Song> songs,int requested){
        motionGeneration++;
        outgoingTrackIndex = -1;
        queuedTransportStep = 0;
        cardExitAnimating = false;
        releaseCardVelocity();
        for(FrameLayout v:cards.values())v.animate().cancel();
        cards.clear();cardLyrics.clear();stage.removeAllViews();
        tracks.clear();if(songs!=null)tracks.addAll(songs);
        index=tracks.isEmpty()?0:Math.min(Math.max(0,requested),tracks.size()-1);
        initialDeckGeneration++;
        initialDeckPresented = false;
        ensureInitialCards();
        stage.post(this::ensureInitialCards);
        updateText();updateCoverAccentForSelected();requestIfLow();
        shownRowsSize=-1;
        if (discoveryRowsReady) renderDiscoveryRows(false);
    }
    public void appendTracks(List<Song> songs){
        if(songs!=null)tracks.addAll(songs);
        // Do not snap an exiting card back behind the deck while a new batch loads.
        if (!cardExitAnimating) layoutCards(false);
        ensureInitialCards();updateText();
        shownRowsSize = -1;
        if (discoveryRowsReady) renderDiscoveryRows(false);
        if (tracks.size() > requestedAtSize) requestedAtSize=-1;
    }
    public void setLoading(boolean busy){
        loading=busy;updateText();
        discoveryFooter.setVisibility(busy ? VISIBLE : GONE);
        if (busy) {
            discoveryLoadingGlyph.setRunningIndeterminate();
            discoveryLoadingText.setText("加载中");
        } else {
            discoveryLoadingGlyph.setPending();
            discoveryLoadingText.setText("");
        }
    }
    public void setStatus(String s){
        status.setText(s==null?"":s);
        status.setVisibility(s!=null && (s.contains("重试") || s.contains("失败")) ? VISIBLE : GONE);
    }
    private void requestIfLow(){
        if(!loading && listener!=null && tracks.size()-index<=LOOKAHEAD+1)listener.onNeedMore();
    }
    private void updateText() {
        if (tracks.isEmpty()) {
            title.setText("正在发现好音乐");
            subtitle.setText("从你的收藏寻找新声音");
            position.setText("");
            return;
        }
        Song current = tracks.get(index);
        title.setText(current.title);
        subtitle.setText(current.artist);
        position.setText("第 " + (index+1) + " 首");
        if (discoveryRowsReady) updateDiscoveryHighlight();
        if (status.getVisibility() == VISIBLE && tracks.size() - index > 2)
            status.setVisibility(GONE);
    }
    private FrameLayout buildCard(Song song, int cardIndex) {
        Context c = getContext();
        FrameLayout card = new FrameLayout(c);
        card.setElevation(dp(7));
        card.setBackground(Ui.round(0xff151c2c, 18, c));
        card.setClipToOutline(true);
        ArtworkFlipView flip = new ArtworkFlipView(c);
        ImageView art = new ImageView(c);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setContentDescription("点击封面翻转查看歌词，上下滑动切换歌曲");
        art.setOnTouchListener((v, event) -> handleTouch(event, true));
        FrameLayout back = new FrameLayout(c);
        back.setBackgroundColor(0xff111827);
        FadingLyricsFrame lyricsFrame = new FadingLyricsFrame(c);
        LyricGestureScrollView scroll = new LyricGestureScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout lines = new LinearLayout(c);
        lines.setOrientation(LinearLayout.VERTICAL);
        lines.setGravity(Gravity.CENTER_HORIZONTAL);
        lines.setPadding(dp(12),dp(54),dp(12),dp(54));
        scroll.addView(lines);
        lyricsFrame.addView(scroll, new FrameLayout.LayoutParams(-1,-1));
        back.addView(lyricsFrame, new FrameLayout.LayoutParams(-1,-1));
        TextView returnFront = label("‹", 27f, 0xffd4e1f5, false);
        returnFront.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        returnFront.setPadding(dp(14),0,0,0);
        returnFront.setContentDescription("返回封面");
        back.addView(returnFront, new FrameLayout.LayoutParams(dp(52),dp(48),Gravity.TOP|Gravity.START));
        returnFront.setOnClickListener(v -> flipCard(cardIndex));
        flip.setFaces(art,back);
        card.addView(flip, new FrameLayout.LayoutParams(-1,-1));
        CardLyrics holder = new CardLyrics(song,flip,scroll,lines);
        cardLyrics.put(cardIndex,holder);
        scroll.setGestureObserver(new LyricGestureScrollView.GestureObserver() {
            @Override public void onDown(MotionEvent e) { holder.userDragging = true; }
            @Override public void onMove(MotionEvent e, boolean moved) { }
            @Override public void onUp(MotionEvent e, boolean moved, boolean cancelled) {
                holder.userDragging = false;
                if (moved && !cancelled) seekLyricAtCenter(holder);
            }
        });
        if (song.coverUrl != null && !song.coverUrl.trim().isEmpty()) {
            ImageLoader.load(song.coverUrl, art, (bmp,color) -> {
                if (cardIndex == index && cardLyrics.get(cardIndex) == holder)
                    applyCoverAccent(color);
            });
        }
        return card;
    }
    private void layoutCards(boolean animate){
        if(stage.getWidth()<=0||stage.getHeight()<=0)return;
        java.util.HashSet<Integer> freshViews = new java.util.HashSet<>();
        int[] wanted=new int[]{index-2,index-1,index+3,index+2,index+1,index};
        for(int n:wanted){
            if(n<0||n>=tracks.size()||cards.containsKey(n))continue;
            FrameLayout v=buildCard(tracks.get(n),n);
            int side=Math.max(dp(180),Math.min(dp(330),Math.min(stage.getWidth()-dp(26),stage.getHeight()-dp(55))));
            FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(side,side,Gravity.CENTER);
            stage.addView(v,0,cp);cards.put(n,v);freshViews.add(n);
        }
        for(Integer n:new ArrayList<>(cards.keySet())){
            if(n<index-2||n>index+3){View v=cards.remove(n);if(v!=null){v.animate().cancel();stage.removeView(v);cardLyrics.remove(n);}}
        }
        // Back-to-front painter order. The current card is always the foreground object.
        for(int n=index+3;n>=index-2;n--){View v=cards.get(n);if(v!=null)v.bringToFront();}
        View foreground=cards.get(index);
        if(foreground!=null)foreground.bringToFront();
        if(outgoingTrackIndex>=0){View exiting=cards.get(outgoingTrackIndex);if(exiting!=null)exiting.bringToFront();}
        for(Map.Entry<Integer,FrameLayout> e:cards.entrySet()){
            if(e.getKey()==outgoingTrackIndex) continue;
            int delta=e.getKey()-index;View v=e.getValue();
            float scale,ty,alpha,rotation;
            if(delta==0){scale=1;ty=0;alpha=1;rotation=0;}
            else if(delta>0){scale=1f-.075f*Math.min(delta,3);ty=-dp(19)*Math.min(delta,3);alpha=delta==3?.52f:1f;rotation=delta%2==0?2.0f:-1.6f;}
            else {scale=.78f;ty=dp(120);alpha=0f;rotation=delta*3f;}
            if(animate && !freshViews.contains(e.getKey()) && !SpringMotion.isReducedMotion()){
                v.animate().cancel();
                v.animate().translationX(0f).translationY(ty).scaleX(scale).scaleY(scale).alpha(alpha).rotation(rotation)
                        .setStartDelay(delta>0?Math.min(delta*30,90):0)
                        .setDuration(355L).setInterpolator(SpringMotion.SOFT).start();
            }else{
                v.animate().cancel();v.setTranslationX(0f);v.setTranslationY(ty);v.setScaleX(scale);v.setScaleY(scale);
                v.setAlpha(alpha);v.setRotation(rotation);
            }
        }
    }
    /** Let fling velocity, not a fixed 120dp wall, control the foreground card. */
    private boolean handleTouch(MotionEvent ev, boolean onCover) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                // Do not let a second touch restart/re-layout the arriving card
                // while the current inertial flight is still in progress.
                if (cardExitAnimating) return true;
                releaseCardVelocity();
                cardVelocity = VelocityTracker.obtain();
                cardVelocity.addMovement(ev);
                startX = ev.getX(); startY = ev.getY();
                lastCardDragX = 0f; lastCardDragY = 0f;
                downAt = android.os.SystemClock.uptimeMillis();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (cardExitAnimating) return true;
                if (cardVelocity != null) cardVelocity.addMovement(ev);
                float dx = ev.getX() - startX;
                float dy = ev.getY() - startY;
                View front = cards.get(index);
                if (front != null && !cardExitAnimating) {
                    // Ease finger movement slightly but do not hard-clip at a stage edge.
                    // A horizontal gesture from the left third remains reserved for
                    // the existing discovery-queue page transition in dispatchTouchEvent.
                    float range = Math.max(stage.getWidth(), stage.getHeight()) * .95f;
                    lastCardDragX = Math.max(-range, Math.min(range, dx * .77f));
                    lastCardDragY = Math.max(-range, Math.min(range, dy * .77f));
                    front.animate().cancel();
                    front.setTranslationX(lastCardDragX);
                    front.setTranslationY(lastCardDragY);
                    float dominant = Math.abs(dx) > Math.abs(dy) ? dx : dy;
                    front.setRotation(Math.max(-11f, Math.min(11f, dominant / dp(28f))));
                    float lift = Math.min(.065f, (Math.abs(dx) + Math.abs(dy)) / dp(1600f));
                    front.setScaleX(1f - lift);
                    front.setScaleY(1f - lift);
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (cardExitAnimating) { releaseCardVelocity(); return true; }
                if (cardVelocity != null) { cardVelocity.addMovement(ev); cardVelocity.computeCurrentVelocity(1000); }
                float vx = cardVelocity == null ? 0f : cardVelocity.getXVelocity();
                float vy = cardVelocity == null ? 0f : cardVelocity.getYVelocity();
                float dx = ev.getX() - startX;
                float dy = ev.getY() - startY;
                long dt = Math.max(1L, android.os.SystemClock.uptimeMillis() - downAt);
                boolean horizontal = Math.abs(dx) > Math.abs(dy) * 1.25f;
                float distance = horizontal ? dx : dy;
                float speed = horizontal ? vx : vy;
                boolean commit = Math.abs(distance) > dp(70)
                        || (Math.abs(distance) > dp(20) && Math.abs(speed) > dp(540));
                releaseCardVelocity();
                if (commit && !cardExitAnimating) {
                    // Up and right advance; down and left return to the previous song.
                    int direction = horizontal ? (dx > 0f ? 1 : -1) : (dy < 0f ? 1 : -1);
                    int target = index + direction;
                    if (target >= 0 && target < tracks.size()) {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                        go(direction, horizontal, vx, vy);
                    } else {
                        layoutCards(true);
                        if (target >= tracks.size()) requestIfLow();
                    }
                } else {
                    layoutCards(true);
                    if (onCover && Math.abs(dx) < dp(15) && Math.abs(dy) < dp(15) && dt < 420)
                        flipCard(index);
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                releaseCardVelocity();
                if (!cardExitAnimating) layoutCards(true);
                return true;
            default: return true;
        }
    }

    private void releaseCardVelocity() {
        if (cardVelocity != null) { cardVelocity.recycle(); cardVelocity = null; }
    }

    @Override protected void onDetachedFromWindow() {
        releaseCardVelocity();
        motionGeneration++; // invalidate every late animation completion callback
        queuedTransportStep = 0;
        cardExitAnimating = false;
        super.onDetachedFromWindow();
    }

    /**
     * V123: promote the ALREADY PRELOADED stack directly from the last drawn
     * values. Do not call layoutCards(animated) during a fling: that method
     * creates/decodes neighbours and starts an incoming animation which the old
     * go() promptly cancelled and restarted from a synthetic .865-scale pose.
     * This continuous transform never changes the face's coordinates abruptly.
     */
    private void promoteCardsDuringFlight(int exitingIndex) {
        // Keep the same deterministic back-to-front order as the V118 deck.
        for (int n = index + 3; n >= index - 2; n--) {
            View card = cards.get(n);
            if (card != null && n != exitingIndex) card.bringToFront();
        }
        for (Map.Entry<Integer, FrameLayout> entry : cards.entrySet()) {
            int n = entry.getKey();
            if (n == exitingIndex) continue;
            View card = entry.getValue();
            int delta = n - index;
            float scale, ty, alpha, rotation;
            if (delta == 0) { scale = 1f; ty = 0f; alpha = 1f; rotation = 0f; }
            else if (delta > 0) {
                int depth = Math.min(delta, 3);
                scale = 1f - .075f * depth;
                ty = -dp(19) * depth;
                alpha = delta == 3 ? .52f : 1f;
                rotation = delta % 2 == 0 ? 2f : -1.6f;
            } else { scale = .78f; ty = dp(120); alpha = 0f; rotation = delta * 3f; }
            card.animate().cancel();
            // No setAlpha(), setTranslationY() or setScaleX() at the handoff.
            // ViewPropertyAnimator samples the live gesture/previous-frame values.
            card.animate().translationX(0f).translationY(ty)
                    .scaleX(scale).scaleY(scale).alpha(alpha).rotation(rotation)
                    .setStartDelay(0L)
                    .setDuration(delta == 0 ? 455L : 390L)
                    .setInterpolator(SpringMotion.SOFT).start();
        }
    }

    /** Transport buttons and swipes share the same velocity-aware V118 flight. */
    private void go(int dir) {
        lastCardDragX = lastCardDragY = 0f;
        go(dir, false, 0f, 0f);
    }

    private void go(int dir, boolean horizontal, float velocityX, float velocityY) {
        if (cardExitAnimating) {
            // Never cancel a partially visible outgoing card or snap the new
            // foreground back to its resting position on repeated button taps.
            queuedTransportStep = dir;
            return;
        }
        int next = index + dir;
        if (next < 0) { layoutCards(true); return; }
        if (next >= tracks.size()) { layoutCards(true); requestIfLow(); updateText(); return; }
        int exiting = index;
        int motion = ++motionGeneration;
        View outgoing = cards.get(exiting);
        index = next;
        boolean animated = outgoing != null && !SpringMotion.isReducedMotion();
        outgoingTrackIndex = animated ? exiting : -1;
        cardExitAnimating = animated;
        if (animated) {
            // The requested next card is normally in the two-sided preloaded
            // stack. Only a genuinely missing card needs the cold-path layout.
            if (!cards.containsKey(index)) layoutCards(false);
            promoteCardsDuringFlight(exiting);
            outgoing.bringToFront();
            outgoing.animate().cancel();
            float speed = Math.abs(horizontal ? velocityX : velocityY);
            float push = Math.min(dp(155), speed * .045f);
            float flightY = Math.max(stage.getHeight() * .92f, outgoing.getHeight() + dp(105));
            float flightX = Math.max(stage.getWidth() * .92f, outgoing.getWidth() + dp(105));
            float targetX = horizontal ? (dir > 0 ? flightX + push : -flightX - push)
                    : lastCardDragX * .30f;
            float targetY = horizontal ? lastCardDragY * .30f
                    : (dir > 0 ? -flightY - push : flightY + push);
            long duration = Math.max(255L, Math.min(420L,
                    405L - (long)(speed / Math.max(1f, dp(14)))));
            outgoing.animate().translationX(targetX).translationY(targetY)
                    .rotation(horizontal ? (dir > 0 ? 15f : -15f) : (dir > 0 ? -13f : 13f))
                    .scaleX(.90f).scaleY(.90f).alpha(0f)
                    .setStartDelay(0L)
                    .setDuration(duration).setInterpolator(SpringMotion.FOLLOW)
                    .withEndAction(() -> {
                        if (motion == motionGeneration) outgoing.setAlpha(0f);
                        // DO NOT call layoutCards(false) here: flight lasts 255-420ms,
                        // while the incoming card is still springing in for 455ms.
                    }).start();
            // Reconcile neighbours ONLY after both independent animations finish.
            // Using one coalesced delayed reconciliation eliminates the V118/V122
            // premature cancel/reset and also postpones next-card construction.
            stage.postDelayed(() -> {
                if (motion != motionGeneration || index != next) return;
                outgoingTrackIndex = -1;
                cardExitAnimating = false;
                layoutCards(false);
                int queued = queuedTransportStep;
                queuedTransportStep = 0;
                if (queued != 0) go(queued);
            }, 490L);
        } else {
            cardExitAnimating = false;
            layoutCards(false);
        }
        updateText();
        durationMs = tracks.get(index).durationMs;
        progressMs = 0;
        seek.setProgress(0);
        elapsed.setText("0:00");
        duration.setText(formatTime(durationMs));
        if (animated) {
            // Keep expensive accent sampling, service routing and playlist refresh
            // off the gesture release / first animation frames. Still switch song
            // while the outgoing card is departing (not after a dead pause).
            stage.postDelayed(() -> {
                if (motion != motionGeneration || index != next) return;
                updateCoverAccentForSelected();
                if (listener != null) listener.onPositionChanged(index);
                requestIfLow();
            }, 220L);
        } else {
            updateCoverAccentForSelected();
            if (listener != null) listener.onPositionChanged(index);
            requestIfLow();
        }
    }

}
