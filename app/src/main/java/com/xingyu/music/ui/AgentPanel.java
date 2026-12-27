package com.xingyu.music.ui;

import android.content.Context;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.animation.ValueAnimator;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.text.SpannableStringBuilder;
import android.view.animation.LinearInterpolator;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.text.Spannable;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.URLSpan;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import com.xingyu.music.data.AgentConversationStore;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.xingyu.music.model.Song;
import com.xingyu.music.agent.AgentTasteFeedback;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Native conversational Agent surface.
 *
 * R10 keeps the R5 Agent runtime/toolchain frozen. This class owns presentation only:
 * - floating header + composer/suggestions that sit above the transcript like commercial AI chat,
 * - the supplied inline lattice activity directly beneath each user prompt,
 * - fogged spatial background,
 * - direct-play song links rendered over the existing Markdown answer.
 */
public final class AgentPanel extends FrameLayout {
    public interface Callbacks {
        void onSend(String text);
        void onVoice();
        void onClose();
        default void onChoiceSurfaceClosed() {}
        default AgentTasteFeedback feedback(){return null;}
        void onSettings();
        void onPlaySongLink(Song song);
        void onNewConversation();
        void onSelectConversation(String id);
        void onRenameConversation(String id, String title);
        void onDeleteConversation(String id);
    }

    private Callbacks callbacks;
    private AgentFeedbackCard feedbackCard;
    private AgentFeedbackCard.Manager feedbackManager;

    public void showFeedback(AgentTasteFeedback.Offer offer) {
        AgentTasteFeedback store=callbacks==null?null:callbacks.feedback();
        if(store==null||offer==null)return;
        feedbackCard=new AgentFeedbackCard(getContext(),store,offer,this::manageFeedback);
        frost(feedbackCard,false);
        LinearLayout.LayoutParams lp=Ui.lp(-1,-2);Ui.margins(lp,5,3,10,7,getContext());
        messages.addView(feedbackCard,lp);
        // Include the new controls at the live edge; never pull a reader back.
        if(followLatest)scheduleFollowLatest();
    }
    private void manageFeedback(){
        if(feedbackManager!=null||busyWithTurn()||choicePanel!=null)return;
        AgentTasteFeedback store=callbacks==null?null:callbacks.feedback();
        if(store==null)return;
        feedbackManager=new AgentFeedbackCard.Manager(getContext(),store,bottomInset,agentStars,transcript,()->{
            dismissFeedback();if(feedbackCard!=null&&!feedbackCard.offerEmpty())feedbackCard.select(0);
        });
        addView(feedbackManager,Ui.frame(-1,-1,Gravity.FILL));
        feedbackManager.open();
    }
    private void dismissFeedback(){
        if(feedbackManager!=null){removeView(feedbackManager);feedbackManager=null;}
    }

    private final AgentOrbView orb;
    private final TextView subtitle;
    private final ScrollView scroll;
    private final LinearLayout messages;
    private final LinearLayout bottomDock;
    private final View suggestions;
    private final AgentLatestJumpView latestJump;
    private boolean followLatest = true;
    private boolean agentRunning;
    // Presentation-only incremental reveal. The Runtime/network and conversation storage
    // always receive the full answer; we parse Markdown only once before clipping spans.
    private ValueAnimator answerRevealAnimator;
    private TextView revealingAnswer;
    private SpannableStringBuilder completeStyledAnswer;
    private int revealGeneration;
    private boolean scrollFollowScheduled;
    private boolean trackingTranscriptDrag;
    private float transcriptDownY;
    private final AgentSessionDrawer conversationDrawer;
    private float pointerDownX, pointerDownY;
    private boolean edgeSwipeCandidate, interceptingDrawer;
    private float startingDrawerProgress;
    private long dragLastTime; private float dragLastX;
    private final int touchSlop;
    private final EditText input;
    private final FrameLayout mic;
    private final ArrayList<Song> songCandidates = new ArrayList<>();
    private boolean listening;
    private AgentTraceCard activeTrace;
    private final StringBuilder activeTraceDetail = new StringBuilder();
    private AgentWorkReceipt receipt;
    private AgentReceiptPanel receiptPanel;
    private String taskOutcome = "";
    private long activeTraceStartedAt;
    private int lastKeyboardInset = -1;
    private AgentChoicePanel choicePanel, retiringChoicePanel;
    public interface ChoiceSubmit { void send(int[] indices,String label); }
    public void showChoice(com.xingyu.music.agent.AgentRuntime.ChoiceForm form,ChoiceSubmit send){
        stopAnswerReveal(true);
        AgentChoicePanel previous=choicePanel!=null?choicePanel:retiringChoicePanel;
        float continuity=previous==null?0f:previous.visibleFraction();
        removeChoiceLayers(false);
        suggestions.animate().cancel();suggestions.setVisibility(GONE);
        final AgentChoicePanel[] handle={null};
        handle[0]=new AgentChoicePanel(getContext(),form,(indices,label)->{
            if(choicePanel!=handle[0])return;
            clearChoice();send.send(indices,label);
        },()->{
            if(choicePanel!=handle[0])return;
            if(callbacks!=null)callbacks.onChoiceSurfaceClosed();
            clearChoice();
            if(inputText().trim().isEmpty())setInputText(form.originalRequest);
            subtitle.setText("编辑后点发送");
            focusInput();
        },this::syncChoicePosition);
        choicePanel=handle[0];subtitle.setText("等待选择 · 请点选下方选项");
        updateLatestJumpVisibility();
        applyMistGlass(choicePanel, null);
        bottomDock.addView(choicePanel,0,Ui.lp(-1,-2));
        choicePanel.enter(continuity);
        choicePanel.announceForAccessibility(form.title);
    }
    private void clearChoice(){
        if(choicePanel==null)return;
        AgentChoicePanel outgoing=choicePanel;choicePanel=null;retiringChoicePanel=outgoing;
        outgoing.retire(()->{
            if(retiringChoicePanel!=outgoing)return;
            retiringChoicePanel=null;bottomDock.removeView(outgoing);restoreSuggestionsAfterChoice();
        });
    }
    private void removeChoiceLayers(boolean restoreSuggestions){
        if(choicePanel!=null){choicePanel.stopDrawer();bottomDock.removeView(choicePanel);choicePanel=null;}
        if(retiringChoicePanel!=null){
            retiringChoicePanel.stopDrawer();bottomDock.removeView(retiringChoicePanel);retiringChoicePanel=null;
        }
        if(restoreSuggestions)restoreSuggestionsAfterChoice();
    }
    private void restoreSuggestionsAfterChoice(){
        if(choicePanel==null&&retiringChoicePanel==null&&lastKeyboardInset<=0){
            suggestions.setTranslationY(0);suggestions.setAlpha(1f);suggestions.setVisibility(VISIBLE);
        }
        scheduleKeyboardSync();
    }
    // Reserve one final scroll range. Traverse it in sync with the visible
    // glass edge instead of jumping by the full panel height on its first frame.
    private int choiceOffset(){
        AgentChoicePanel panel=choicePanel!=null?choicePanel:retiringChoicePanel;
        if(panel==null)return 0;
        int delta=Math.max(0,panel.getHeight()-(lastKeyboardInset>0?0:Ui.dp(getContext(),44)));
        // During the first layout the scroll range may still belong to the
        // previous dock. Never subtract height that hasn't been reserved yet.
        int base=bottomDock.getHeight()+Ui.dp(getContext(),8)-delta+Math.round(-lastDockTargetY);
        int reserved=Math.max(0,Math.min(delta,scroll.getPaddingBottom()-base));
        return Math.max(0,reserved-Math.round(delta*panel.visibleFraction()));
    }
    private void syncChoicePosition(){
        if(followLatest&&!trackingTranscriptDrag&&scroll.getHeight()>0)
            scroll.scrollTo(0,Math.max(0,latestScrollY()-choiceOffset()));
    }
    private View pendingPermissionCard;
    private Runnable pendingPermissionAction;
    private TextView permissionAcceptButton;
    private String permissionAcceptLabel;
    private FrameLayout messageActionsLayer;
    private boolean keyboardSyncPending;
    private float lastDockTargetY=Float.NaN;
    private final Rect keyboardVisibleFrame=new Rect();
    private final int[] keyboardDockLocation=new int[2];
    private final Runnable keyboardSyncFrame=()->{
        keyboardSyncPending=false;
        syncKeyboardInset();
    };
    private final ViewTreeObserver.OnGlobalLayoutListener keyboardListener = this::scheduleKeyboardSync;

    private final LabBackdropFrame transcript;
    private final StarfieldView agentStars;
    private final LinearLayout header;
    private final AgentHeaderFog headerFog;
    private final AgentHeaderFog bottomFog;
    private int topInset;
    private int bottomInset;

    public AgentPanel(Context context) {
        super(context);
        setClickable(true);
        setFocusable(true);
        setClipChildren(false);
        agentStars = new StarfieldView(context);
        addView(agentStars, Ui.frame(-1, -1, Gravity.FILL));
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        // Transcript owns the whole surface. Header and composer are floating layers above it.
        scroll = new ScrollView(context) {
            @Override public boolean onInterceptTouchEvent(MotionEvent event) {
                observeTranscriptGesture(event);
                return super.onInterceptTouchEvent(event);
            }
            @Override public boolean onTouchEvent(MotionEvent event) {
                observeTranscriptGesture(event);
                return super.onTouchEvent(event);
            }
        };
        // Padding reserves resting space; drawing must extend through it into the floating fog.
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        messages = Ui.column(context);
        messages.setPadding(Ui.dp(context, 4), 0, Ui.dp(context, 4), Ui.dp(context, 8));
        scroll.addView(messages, new ScrollView.LayoutParams(-1, -2));
        scroll.setPadding(0, Ui.dp(context, 82), 0, Ui.dp(context, 126));
        transcript = new LabBackdropFrame(context);
        transcript.addView(scroll, Ui.frame(-1, -1, Gravity.FILL));
        addView(transcript, Ui.frame(-1, -1, Gravity.FILL));
        messages.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) -> {
            // Handles tool rows, cascade disclosure, and long answers as they grow.
            if (b - t != ob - ot) onTranscriptContentChanged();
        });
        addWelcome();

        header = Ui.row(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(Ui.dp(context, 9), Ui.dp(context, 6), Ui.dp(context, 5), Ui.dp(context, 6));
        orb = new AgentOrbView(context);
        header.addView(orb, Ui.lp(Ui.dp(context, 44), Ui.dp(context, 44)));

        LinearLayout heading = Ui.column(context);
        heading.setPadding(Ui.dp(context, 10), 0, Ui.dp(context, 4), 0);
        TextView title = Ui.text(context, "Lunaxy Agent", 17.8f, Ui.TEXT, true);
        subtitle = Ui.text(context, "Listen · Discover · Act", 10.6f, Ui.TEXT_2, false);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        heading.addView(title, Ui.lp(-1, Ui.dp(context, 25)));
        heading.addView(subtitle, Ui.lp(-1, Ui.dp(context, 17)));
        header.addView(heading, new LinearLayout.LayoutParams(0, Ui.dp(context, 48), 1f));
        // The title itself is the history affordance. No extra clutter in the toolbar.
        heading.setClickable(true);
        heading.setContentDescription("查看 Agent 历史会话");
        heading.setOnClickListener(v -> openConversations());
        title.setText("Lunaxy Agent");

        FrameLayout settings = Ui.iconButton(context, IconView.Type.TUNE, 40, Ui.TEXT_2, Color.TRANSPARENT);
        settings.setContentDescription("Agent 设置");
        settings.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            if (callbacks != null) callbacks.onSettings();
        });
        header.addView(settings, Ui.lp(Ui.dp(context, 40), Ui.dp(context, 40)));
        FrameLayout close = Ui.iconButton(context, IconView.Type.CLOSE, 40, Ui.TEXT_2, Color.TRANSPARENT);
        close.setContentDescription("关闭 Agent");
        close.setOnClickListener(v -> { if (callbacks != null) callbacks.onClose(); });
        header.addView(close, Ui.lp(Ui.dp(context, 40), Ui.dp(context, 40)));

        FrameLayout.LayoutParams hp = Ui.frame(-1, Ui.dp(context, 62), Gravity.TOP);
        hp.leftMargin = Ui.dp(context, 14);
        hp.rightMargin = Ui.dp(context, 14);
        hp.topMargin = Ui.dp(context, 11);
        headerFog = new AgentHeaderFog(agentStars, transcript, false);
        bottomFog = new AgentHeaderFog(agentStars, transcript, true);
        addView(headerFog, Ui.frame(-1, headerFog.glassHeightPx(), Gravity.TOP));
        scroll.setOnScrollChangeListener((View view, int x, int y, int oldX, int oldY) -> {
            if (!followLatest && y > oldY && distanceFromLatest() <= Ui.dp(getContext(), 10)) followLatest = true;
            updateLatestJumpVisibility();
            headerFog.invalidate();
            if (bottomFog != null) bottomFog.invalidate();
        });
        addView(header, hp);

        bottomDock = Ui.column(context);
        bottomDock.setClipChildren(false);
        addView(bottomFog, Ui.frame(-1, bottomFog.glassHeightPx(), Gravity.BOTTOM));
        bottomDock.setPadding(Ui.dp(context, 14), Ui.dp(context, 12), Ui.dp(context, 14), Ui.dp(context, 11));
        suggestions = suggestionStrip(context);
        bottomDock.addView(suggestions, Ui.lp(-1, Ui.dp(context, 44)));

        LinearLayout composer = Ui.row(context);
        composer.setGravity(Gravity.CENTER_VERTICAL);
        composer.setPadding(Ui.dp(context, 6), Ui.dp(context, 5), Ui.dp(context, 5), Ui.dp(context, 5));
        input = new EditText(context);
        input.setSingleLine(false);
        input.setMaxLines(4);
        input.setMinHeight(Ui.dp(context, 52));
        input.setMaxHeight(Ui.dp(context, 112));
        input.setTextColor(Ui.TEXT);
        input.setHintTextColor(Ui.DIM);
        input.setHint("给 Lunaxy Agent 发消息");
        input.setTextSize(14.5f);
        input.setBackgroundColor(Color.TRANSPARENT);
        input.setPadding(Ui.dp(context, 10), Ui.dp(context, 7), Ui.dp(context, 7), Ui.dp(context, 7));
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        composer.addView(input, new LinearLayout.LayoutParams(0, -2, 1f));

        mic = Ui.iconButton(context, IconView.Type.MIC, 46, Ui.CYAN, Color.TRANSPARENT);
        mic.setContentDescription("语音输入");
        mic.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            if (callbacks != null) callbacks.onVoice();
        });
        composer.addView(mic, Ui.lp(Ui.dp(context, 46), Ui.dp(context, 46)));
        FrameLayout send = Ui.iconButton(context, IconView.Type.SPARK, 46, Ui.CYAN, Color.TRANSPARENT);
        send.setContentDescription("发送给 Agent");
        send.setOnClickListener(v -> submit());
        composer.addView(send, Ui.lp(Ui.dp(context, 46), Ui.dp(context, 46)));
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) { submit(); return true; }
            return false;
        });
        LinearLayout.LayoutParams cp = Ui.lp(-1, -2);
        cp.topMargin = Ui.dp(context, 7);
        bottomDock.addView(composer, cp);

        FrameLayout.LayoutParams bp = Ui.frame(-1, -2, Gravity.BOTTOM);
        addView(bottomDock, bp);
        updateFogBounds(scroll.getPaddingTop(), scroll.getPaddingBottom());
        bottomDock.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> scheduleKeyboardSync());

        latestJump = new AgentLatestJumpView(context);
        // Center the latest-message affordance above the composer. The 48dp touch
        // target stays accessible while AgentLatestJumpView paints a smaller circle.
        FrameLayout.LayoutParams latestLp = Ui.frame(Ui.dp(context, 48), Ui.dp(context, 48),
                Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        latestLp.bottomMargin = Ui.dp(context, 144);
        addView(latestJump, latestLp);
        latestJump.setElevation(Ui.dp(context, 12));
        latestJump.setVisibility(GONE);
        latestJump.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            followLatest = true;
            // Explicit navigation can glide; incremental tool updates use exact edge anchoring.
            scroll.smoothScrollTo(0, latestScrollY());
            updateLatestJumpVisibility();
        });

        conversationDrawer = new AgentSessionDrawer(context, this::applyMistGlass);
        conversationDrawer.setCallbacks(new AgentSessionDrawer.Callbacks() {
            @Override public void onNew() { if (callbacks != null) callbacks.onNewConversation(); }
            @Override public void onSelect(String id) { if (callbacks != null) callbacks.onSelectConversation(id); }
            @Override public void onRename(String id, String name) { if (callbacks != null) callbacks.onRenameConversation(id, name); }
            @Override public void onDelete(String id) { if (callbacks != null) callbacks.onDeleteConversation(id); }
        });
        addView(conversationDrawer, Ui.frame(-1, -1, Gravity.FILL));

        getViewTreeObserver().addOnGlobalLayoutListener(keyboardListener);
    }

    /** Only for surfaces outside the transcript; capturing an ancestor would recurse. */
    public void applyMistGlass(View panel, View dim) {
        panel.setBackground(LabLiquidGlassDrawable.lightMistPanel(panel, agentStars, null, transcript, null, dim));
    }

    public void setCallbacks(Callbacks callbacks) { this.callbacks = callbacks; }
    public void setConversations(List<AgentConversationStore.Conversation> sessions, String selectedId, boolean busy) {
        conversationDrawer.bind(sessions, selectedId, busy);
    }
    public void openConversations() { dismissMessageActions(); conversationDrawer.animateTo(1f); }
    public void closeConversations() { conversationDrawer.animateTo(0f); }
    public boolean isConversationDrawerOpen() { return conversationDrawer.progress() > .01f; }
    public boolean closeConversationsIfOpen() {
        if(feedbackManager!=null){feedbackManager.close();return true;}
        if (!isConversationDrawerOpen()) return false;
        closeConversations(); return true;
    }
    public void showConversation(List<AgentConversationStore.Turn> turns) {
        stopAnswerReveal(false);
        dismissMessageActions();
        clearChoice();
        clearPermissionPrompt();
        dismissFeedback();feedbackCard=null;
        messages.removeAllViews();
        activeTrace = null;
        receipt = null;
        receiptPanel = null;
        taskOutcome = "";
        activeTraceDetail.setLength(0);
        orb.setPhase(AgentOrbView.Phase.IDLE);
        subtitle.setText("Listen · Discover · Act");
        songCandidates.clear();
        if (turns == null || turns.isEmpty()) addWelcome();
        else for (AgentConversationStore.Turn t : turns) {
            if ("user".equals(t.role) || "assistant".equals(t.role)) addBubble(t.content, "user".equals(t.role), false);
        }
        // Preserve V104's history navigation position instead of forcing it to the end.
        followLatest = false;
        agentRunning = false;
        latestJump.setRunning(false);
        scroll.post(() -> { scroll.scrollTo(0, 0); updateLatestJumpVisibility(); });
        closeConversations();
    }
    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if(feedbackManager!=null)return false;
        int action=e.getActionMasked();
        if (action==MotionEvent.ACTION_DOWN) {
            pointerDownX=e.getX();pointerDownY=e.getY();
            edgeSwipeCandidate=pointerDownX<Math.max(Ui.dp(getContext(), 34), getWidth() / 3f) || isConversationDrawerOpen();
            interceptingDrawer=false;
            startingDrawerProgress=conversationDrawer.progress();
        } else if (action==MotionEvent.ACTION_MOVE && edgeSwipeCandidate) {
            float dx=e.getX()-pointerDownX, dy=e.getY()-pointerDownY;
            boolean opening = !isConversationDrawerOpen();
            if ((opening ? dx > touchSlop * 1.4f : Math.abs(dx) > touchSlop * 1.4f)
                    && Math.abs(dx)>Math.abs(dy)*1.18f) {
                interceptingDrawer=true;
                conversationDrawer.haltAnimation();
                return true;
            }
        }
        return super.onInterceptTouchEvent(e);
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!interceptingDrawer) return super.onTouchEvent(e);
        int action=e.getActionMasked();
        if (action==MotionEvent.ACTION_MOVE) {
            float x=e.getX();
            float diff=x-pointerDownX;
            conversationDrawer.setProgress(startingDrawerProgress+diff/Math.max(1f,conversationDrawer.drawerWidth()));
            dragLastTime=android.os.SystemClock.uptimeMillis(); dragLastX=x;
            return true;
        }
        if (action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL) {
            long now=android.os.SystemClock.uptimeMillis();
            float movement=e.getX()-pointerDownX;
            float width=Math.max(1f,conversationDrawer.drawerWidth());
            // ACTION_UP may arrive without an intermediate MOVE: settle from the actual finger position.
            conversationDrawer.setProgress(startingDrawerProgress+movement/width);
            float velocity=(now-dragLastTime < 140 && now>dragLastTime)
                    ? (e.getX()-dragLastX)/(now-dragLastTime) *1000f : 0f;
            // About half V101's required travel; opposite-direction swipes close the drawer.
            float threshold=width*.23f;
            float target;
            if(startingDrawerProgress<.5f) target=(movement>=threshold || velocity>430f)?1f:0f;
            else target=(movement<=-threshold || velocity< -430f)?0f:1f;
            if (action==MotionEvent.ACTION_CANCEL) target=startingDrawerProgress>.5f?1f:0f;
            conversationDrawer.animateTo(target);
            interceptingDrawer=false;edgeSwipeCandidate=false;return true;
        }
        return true;
    }


    /** Latest real Song objects returned by search/recommendation tools. UI-only; no model round-trip. */
    public void setSongCandidates(List<Song> songs) {
        songCandidates.clear();
        if (songs == null) return;
        for (Song song : songs) {
            if (song == null || song.title == null || song.title.trim().isEmpty()) continue;
            songCandidates.add(song);
            if (songCandidates.size() >= 48) break;
        }
        // Longest titles first avoids a shorter title stealing a span inside a longer one.
        songCandidates.sort(Comparator.comparingInt((Song s) -> s.title == null ? 0 : s.title.length()).reversed());
    }

    public void setInputText(String text) { input.setText(text == null ? "" : text); input.setSelection(input.length()); }

    public void matchHomeStarfield(int accent, float speed) {
        agentStars.setBackgroundColor(Ui.BG);
        agentStars.setAccentColor(accent);
        agentStars.setMotionSpeedMultiplier(speed);
    }

    public void setWindowInsets(int top, int bottom) {
        if (topInset == top && bottomInset == bottom) return;
        topInset = top;
        bottomInset = bottom;
        FrameLayout.LayoutParams headerParams = (FrameLayout.LayoutParams) header.getLayoutParams();
        headerParams.topMargin = top + Ui.dp(getContext(), 11);
        header.setLayoutParams(headerParams);
        int side = Ui.dp(getContext(), 14);
        bottomDock.setPadding(side, Ui.dp(getContext(), 12), side, bottom + Ui.dp(getContext(), 11));
        FrameLayout.LayoutParams jumpParams = (FrameLayout.LayoutParams) latestJump.getLayoutParams();
        jumpParams.bottomMargin = bottom + Ui.dp(getContext(), 144);
        latestJump.setLayoutParams(jumpParams);
        scroll.setPadding(0, top + Ui.dp(getContext(), 82), 0, bottom + Ui.dp(getContext(), 126));
        updateFogBounds(scroll.getPaddingTop(), scroll.getPaddingBottom());
    }

    @Override protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (changedView == this && agentStars != null){
            agentStars.setVisibility(visibility);
            if(visibility!=VISIBLE&&callbacks!=null){dismissFeedback();removeChoiceLayers(true);callbacks.onChoiceSurfaceClosed();}
        }
    }
    public String inputText() { return input.getText() == null ? "" : input.getText().toString(); }

    public void focusInput() {
        input.requestFocus();
        input.postDelayed(() -> {
            try {
                InputMethodManager imm = (InputMethodManager)getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
            } catch (Exception ignored) { }
        }, 120L);
    }

    private boolean busyWithTurn() {
        if(feedbackCard!=null&&feedbackCard.editing())return true;
        if (activeTrace == null) return false;
        Toast.makeText(getContext(), "上一条还在处理，输入内容已保留", Toast.LENGTH_SHORT).show();
        return true;
    }

    private void submit() {
        if (busyWithTurn()) return;
        String text = inputText().trim();
        if (text.isEmpty()) return;
        input.setText("");
        appendUser(text);
        if (callbacks != null) callbacks.onSend(text);
    }

    /** One and only auto-scroll: a *new user message* is inserted, including voice intents. */
    public void appendUser(String text) {
        stopAnswerReveal(true);
        dismissMessageActions();
        clearChoice();
        clearPermissionPrompt();
        if(feedbackCard!=null){messages.removeView(feedbackCard);feedbackCard=null;}
        addBubble(text, true);
        // A new message is an explicit request to return to the current conversation edge.
        followLatest = true;
        scheduleFollowLatest();
    }

    /** The supplied lattice is created directly beneath the prompt that caused the work. */
    public void beginExecution() {
        if (activeTrace != null) {
            // A superseded turn must not keep its running rows or ticker alive.
            taskOutcome = "cancelled";
            finishTaskTrace(false, null);
        }
        stopAnswerReveal(true);
        agentRunning = true;
        latestJump.setRunning(true);
        updateLatestJumpVisibility();
        clearChoice();
        clearPermissionPrompt();
        orb.setPhase(AgentOrbView.Phase.THINKING);
        subtitle.setText("Thinking · Tools stay observable");
        receipt = new AgentWorkReceipt();
        receiptPanel = null;
        taskOutcome = "";
        activeTraceStartedAt = android.os.SystemClock.elapsedRealtime();
        activeTraceDetail.setLength(0);
        activeTraceDetail.append("• 已收到请求");
        activeTrace = new AgentTraceCard(getContext(), "处理过程", "正在理解请求", activeTraceDetail.toString(), AgentTraceCard.State.RUNNING);
        frost(activeTrace.detailSurface(),false);
        LinearLayout.LayoutParams lp = Ui.lp(-1, -2);
        lp.topMargin = Ui.dp(getContext(), 3);
        lp.leftMargin = Ui.dp(getContext(), 4);
        lp.rightMargin = Ui.dp(getContext(), 10);
        messages.addView(activeTrace, lp);
        activeTrace.setAlpha(0f);
        activeTrace.setTranslationY(Ui.dp(getContext(), 5));
        activeTrace.animate().alpha(1f).translationY(0f).setDuration(220L).setInterpolator(SpringMotion.SOFT).start();
    }

    public void appendAssistant(String text) {
        boolean waiting="waiting_confirmation".equals(taskOutcome);
        finishTaskTrace(false, null);
        // One layout for a pending decision. A typewriter animation would
        // reflow the transcript underneath the glass during the reveal.
        if(waiting){addBubble(text,false,false);finishAnswerReveal();}
        else revealAssistantAnswer(text);
        subtitle.setText("Listen · Discover · Act");
        orb.setPhase(AgentOrbView.Phase.SPEAKING);
        postDelayed(() -> orb.setPhase(AgentOrbView.Phase.IDLE), 680L);
    }

    /** Rich answer is fully parsed once, including Markdown and song links, then revealed. */
    private void revealAssistantAnswer(String answer) {
        stopAnswerReveal(true);
        TextView bubble = addBubbleView(answer, false, true);
        if (bubble == null) {
            finishAnswerReveal();
            return;
        }
        SpannableStringBuilder complete = new SpannableStringBuilder(bubble.getText());
        if (complete.length() < 8 || SpringMotion.isReducedMotion()) {
            finishAnswerReveal();
            return;
        }
        revealingAnswer = bubble;
        completeStyledAnswer = complete;
        // Keep the off-screen activity indicator in "working" mode until the
        // complete response has become visible, then morph it into the down arrow.
        agentRunning = true;
        latestJump.setRunning(true);
        final String visibleText = complete.toString();
        final int sequence = ++revealGeneration;
        bubble.setText("", TextView.BufferType.SPANNABLE);
        ValueAnimator animator = ValueAnimator.ofInt(0, complete.length());
        answerRevealAnimator = animator;
        animator.setDuration(AgentAnswerReveal.durationMillis(complete.length()));
        animator.setInterpolator(new LinearInterpolator());
        final int[] lastEnd = {0};
        animator.addUpdateListener(frame -> {
            if (sequence != revealGeneration || revealingAnswer != bubble) return;
            int end = AgentAnswerReveal.safeEnd(visibleText, (Integer) frame.getAnimatedValue());
            if (end <= lastEnd[0]) return;
            lastEnd[0] = end;
            // Clipped Spanned already contains exactly the final bold, links and code formatting.
            // Never run the Markdown parser against half-completed backticks or ** markers.
            bubble.setText(complete.subSequence(0, end), TextView.BufferType.SPANNABLE);
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (sequence == revealGeneration) {
                    answerRevealAnimator = null;
                    finishAnswerReveal();
                }
            }
        });
        animator.start();
    }

    private void finishAnswerReveal() {
        if (revealingAnswer != null && completeStyledAnswer != null) {
            revealingAnswer.setText(completeStyledAnswer, TextView.BufferType.SPANNABLE);
            revealingAnswer.setMovementMethod(LinkMovementMethod.getInstance());
            revealingAnswer.setLinksClickable(true);
        }
        revealingAnswer = null;
        completeStyledAnswer = null;
        agentRunning = false;
        latestJump.setRunning(false);
        if (followLatest) scheduleFollowLatest();
        else updateLatestJumpVisibility();
    }

    private void stopAnswerReveal(boolean finishVisible) {
        ++revealGeneration; // invalidate queued callbacks before cancelling the animator
        ValueAnimator old = answerRevealAnimator;
        answerRevealAnimator = null;
        if (old != null) old.cancel();
        if (finishVisible) finishAnswerReveal();
        else { revealingAnswer = null; completeStyledAnswer = null; }
    }

    public void appendTrace(String title, String summary, String detail, boolean done) {
        ensureTrace();
        if (detail != null && !detail.trim().isEmpty()) appendTraceLine("• " + detail.trim());
        activeTrace.update(AgentTraceCard.State.RUNNING, "处理过程", safeSummary(summary, "正在处理"), activeTraceDetail.toString());
    }

    public void setStatus(String text) {
        String label = text == null || text.trim().isEmpty() ? "正在处理" : text.trim();
        orb.setPhase(AgentOrbView.Phase.THINKING);
        if (activeTrace != null) activeTrace.update(AgentTraceCard.State.RUNNING, "处理过程", label, activeTraceDetail.toString());
        else subtitle.setText(label);
    }

    public void setIdleStatus(String text) {
        if (!listening) {
            orb.setPhase(AgentOrbView.Phase.IDLE);
            subtitle.setText("Listen · Discover · Act");
        }
    }

    public void beginTool(String name, String args) {
        ensureTrace();
        String friendly = friendlyTool(name, args);
        orb.setPhase(AgentOrbView.Phase.TOOL);
        receipt.beginTool();
        activeTrace.startToolStep(name, friendly, args);
        activeTrace.update(AgentTraceCard.State.RUNNING, "处理过程", "正在执行 · " + friendly, activeTraceDetail.toString());
    }

    public void finishTool(String name, boolean success, String preview) {
        if (activeTrace == null) return;
        boolean matched = activeTrace.finishToolStep(name, success, preview);
        if (!matched) return; // duplicate, late or unrelated callback
        String friendly = friendlyTool(name, preview);
        AgentToolOutcome state = AgentToolOutcome.fromReceipt(success, preview);
        receipt.record(name, state);
        appendTraceLine("• " + friendly + " · " + state.label);
        String label = friendly + " · " + state.label;
        orb.setPhase(AgentOrbView.Phase.THINKING);
        activeTrace.update(AgentTraceCard.State.RUNNING, "处理过程", label, activeTraceDetail.toString());
    }

    /** Native goal snapshots are independent from chat prose and raw tool attempts. */
    public void setTaskProgress(String stepsJson) {
        if (activeTrace == null || receipt == null) return;
        receipt.progress(stepsJson);
        if (!receipt.needsPanel()) {
            if (receiptPanel != null) messages.removeView(receiptPanel);
            receiptPanel = null;
            return;
        }
        if (receiptPanel == null) {
            receiptPanel = new AgentReceiptPanel(getContext(), receipt);
            frost(receiptPanel,false);
            LinearLayout.LayoutParams lp = Ui.lp(-1, -2);
            lp.setMargins(Ui.dp(getContext(), 6), Ui.dp(getContext(), 6),
                    Ui.dp(getContext(), 10), Ui.dp(getContext(), 6));
            messages.addView(receiptPanel, lp);
        }
        receiptPanel.render(null);
    }

    public void setTaskOutcome(String status) {
        if (activeTrace != null) taskOutcome = status == null ? "" : status;
    }

    private void finishTaskTrace(boolean error, String errorMessage) {
        if (activeTrace == null || receipt == null) return;
        AgentWorkReceipt.Result result = receipt.resolve(taskOutcome, error);
        AgentTraceCard.State state = switch (result.tone) {
            case VERIFIED -> AgentTraceCard.State.DONE;
            case FAILED -> AgentTraceCard.State.FAILED;
            default -> AgentTraceCard.State.INFO;
        };
        activeTrace.endPendingTools();
        if (receiptPanel != null) receiptPanel.render(result.label);
        if (receipt.started() == 0) appendTraceLine("• 本轮未调用工具");
        appendTraceLine("• " + result.label);
        completeExecution(state, result.label);
    }

    public void showError(String message) {
        stopAnswerReveal(true);
        agentRunning = false;
        latestJump.setRunning(false);
        orb.setPhase(AgentOrbView.Phase.ERROR);
        finishTaskTrace(true, message);
        addBubble("⚠ " + (message == null ? "未知错误" : message), false);
        subtitle.setText("Listen · Discover · Act");
    }

    private void ensureTrace() { if (activeTrace == null) beginExecution(); }

    private void appendTraceLine(String line) {
        if (line == null || line.trim().isEmpty()) return;
        if (activeTraceDetail.length() > 0) activeTraceDetail.append('\n');
        activeTraceDetail.append(line.trim());
    }

    private void completeExecution(AgentTraceCard.State state, String summary) {
        if (activeTrace == null) return;
        long elapsed = Math.max(0L, android.os.SystemClock.elapsedRealtime() - activeTraceStartedAt);
        String finalSummary = safeSummary(summary, "处理结束");
        if (receipt.started() > 0) finalSummary += " · " + receipt.started() + " 次工具调用";
        // The lattice already owns its timer on success/error.
        if (state == AgentTraceCard.State.INFO)
            finalSummary += " · " + String.format(Locale.ROOT, "%.1fs", elapsed / 1000f);
        activeTrace.update(state, "处理过程", finalSummary, activeTraceDetail.toString());
        activeTrace = null;
        receipt = null;
        receiptPanel = null;
        activeTraceDetail.setLength(0);
        taskOutcome = "";
    }

    private void observeTranscriptGesture(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                transcriptDownY = event.getY();
                trackingTranscriptDrag = true;
                break;
            case MotionEvent.ACTION_MOVE:
                if (!trackingTranscriptDrag) break;
                float distance = event.getY() - transcriptDownY;
                // Positive finger travel means the reader is moving toward older messages.
                if (distance > touchSlop && latestScrollY() > Ui.dp(getContext(), 14)) {
                    followLatest = false;
                    updateLatestJumpVisibility();
                    trackingTranscriptDrag = false;
                } else if (distance < -touchSlop) {
                    trackingTranscriptDrag = false;
                }
                break;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_UP:
                trackingTranscriptDrag = false;
                break;
            default:
                break;
        }
    }

    private int latestScrollY() {
        return Math.max(0, messages.getHeight() + scroll.getPaddingTop()
                + scroll.getPaddingBottom() - scroll.getHeight());
    }

    private int distanceFromLatest() {
        return Math.max(0, latestScrollY() - scroll.getScrollY());
    }

    private void onTranscriptContentChanged() {
        if (followLatest) scheduleFollowLatest();
        else updateLatestJumpVisibility();
    }

    private void scheduleFollowLatest() {
        if (scrollFollowScheduled) return;
        scrollFollowScheduled = true;
        scroll.postOnAnimation(() -> {
            scrollFollowScheduled = false;
            if (!followLatest || !isAttachedToWindow()) { updateLatestJumpVisibility(); return; }
            syncChoicePosition();
            updateLatestJumpVisibility();
        });
    }

    private void updateLatestJumpVisibility() {
        if (latestJump == null) return;
        // Never mask the conversation drawer, and never cover text while already at the edge.
        boolean away = choicePanel==null&&retiringChoicePanel==null&&!followLatest && distanceFromLatest() > Ui.dp(getContext(), 22);
        if (away) {
            latestJump.setVisibility(VISIBLE);
            latestJump.setRunning(agentRunning);
        } else latestJump.setVisibility(GONE);
    }

    private static String safeSummary(String value, String fallback) {
        String clean = value == null ? "" : value.trim();
        return clean.isEmpty() ? fallback : clean;
    }


    private void frost(View owner, boolean overlay) {
        // Inline cards cannot sample the transcript that contains them.
        if (overlay) applyMistGlass(owner, null);
        else owner.setBackground(LabLiquidGlassDrawable.lightMistPanel(owner, agentStars, null, null, null, null));
    }

    private void dismissMessageActions() {
        if (messageActionsLayer == null) return;
        FrameLayout existing = messageActionsLayer;
        messageActionsLayer = null;
        existing.animate().cancel();
        try { removeView(existing); } catch (Exception ignored) { }
    }

    private void showMessageActions(View anchor, String text) {
        dismissMessageActions();
        if (anchor == null || text == null || text.trim().isEmpty()) return;
        anchor.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        final FrameLayout layer = new FrameLayout(getContext());
        layer.setClickable(true);
        View dim = new View(getContext());
        dim.setBackgroundColor(Color.argb(90, 3, 7, 18));
        dim.setOnClickListener(v -> dismissMessageActions());
        layer.addView(dim, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout menu = Ui.column(getContext());
        menu.setPadding(Ui.dp(getContext(), 7), Ui.dp(getContext(), 8), Ui.dp(getContext(), 7), Ui.dp(getContext(), 8));
        applyMistGlass(menu, dim);
        menu.setElevation(Ui.dp(getContext(), 16));
        TextView caption = Ui.text(getContext(), "消息操作", 10.8f, Ui.TEXT_2, true);
        caption.setPadding(Ui.dp(getContext(), 12), Ui.dp(getContext(), 5), 0, Ui.dp(getContext(), 7));
        menu.addView(caption, Ui.lp(-1, -2));

        TextView copy = messageAction("⧉   复制消息");
        menu.addView(copy, Ui.lp(-1, Ui.dp(getContext(), 47)));
        View separator = new View(getContext());
        separator.setBackgroundColor(Color.argb(36, 197, 214, 255));
        menu.addView(separator, Ui.lp(-1, 1));
        TextView edit = messageAction("✎   修改并重发");
        menu.addView(edit, Ui.lp(-1, Ui.dp(getContext(), 47)));
        copy.setOnClickListener(v -> {
            dismissMessageActions();
            try {
                ClipboardManager cm = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Lunaxy Agent message", text.trim()));
                Toast.makeText(getContext(), "已复制消息", Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) { Toast.makeText(getContext(), "复制失败", Toast.LENGTH_SHORT).show(); }
        });
        edit.setOnClickListener(v -> {
            dismissMessageActions();
            setInputText(text.trim());
            focusInput();
        });

        int[] a = new int[2]; int[] self = new int[2];
        anchor.getLocationOnScreen(a);
        getLocationOnScreen(self);
        int menuWidth = Ui.dp(getContext(), 198);
        int menuHeight = Ui.dp(getContext(), 150);
        int maxX = Math.max(Ui.dp(getContext(), 8), getWidth() - menuWidth - Ui.dp(getContext(), 8));
        int left = Math.max(Ui.dp(getContext(), 8), Math.min(maxX, a[0] - self[0] + anchor.getWidth() - menuWidth));
        int proposedTop = a[1] - self[1] - menuHeight - Ui.dp(getContext(), 7);
        if (proposedTop < Ui.dp(getContext(), 64)) proposedTop = a[1] - self[1] + anchor.getHeight() + Ui.dp(getContext(), 8);
        int top = Math.max(Ui.dp(getContext(), 8), Math.min(Math.max(Ui.dp(getContext(), 8), getHeight() - menuHeight - Ui.dp(getContext(), 8)), proposedTop));
        FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(menuWidth, -2, Gravity.TOP | Gravity.LEFT);
        ml.leftMargin = left;
        ml.topMargin = top;
        layer.addView(menu, ml);
        addView(layer, new FrameLayout.LayoutParams(-1, -1));
        layer.bringToFront();
        messageActionsLayer = layer;
        if (!SpringMotion.isReducedMotion()) {
            menu.setAlpha(0f);
            menu.setScaleX(.94f); menu.setScaleY(.94f);
            menu.setTranslationY(Ui.dp(getContext(), 7));
            menu.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                    .setDuration(225L).setInterpolator(SpringMotion.SOFT).start();
        }
    }

    private TextView messageAction(String label) {
        TextView tv = Ui.text(getContext(), label, 13.5f, Ui.TEXT, true);
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setPadding(Ui.dp(getContext(), 13), 0, Ui.dp(getContext(), 10), 0);
        Ui.applyRipple(tv, Color.argb(39, 160, 202, 250));
        return tv;
    }

    public void showPermissionPrompt(String title, String description, String actionLabel, Runnable action) {
        clearChoice();
        clearPermissionPrompt();
        pendingPermissionAction = action;
        permissionAcceptLabel = actionLabel == null || actionLabel.trim().isEmpty() ? "继续执行" : actionLabel.trim();
        LinearLayout card = Ui.column(getContext());
        // Compact, editorial permission chip. Keep the same single-use authorization callback.
        card.setPadding(Ui.dp(getContext(), 12), Ui.dp(getContext(), 10), Ui.dp(getContext(), 12), Ui.dp(getContext(), 10));
        // Inline permission UI is itself part of the transcript. Sample stars only.
        card.setBackground(LabLiquidGlassDrawable.lightMistPanel(card, agentStars, null, null, null, null));
        TextView headline = Ui.text(getContext(), title == null ? "需要一次确认" : title, 12.8f, Ui.TEXT, true);
        card.addView(headline, Ui.lp(-1, -2));
        TextView body = Ui.text(getContext(), description == null ? "这一步会改动本地歌单或队列。" : description, 10.5f, Ui.TEXT_2, false);
        body.setLineSpacing(Ui.dp(getContext(), 1), 1f);
        LinearLayout.LayoutParams bodyLp = Ui.lp(-1, -2); bodyLp.topMargin = Ui.dp(getContext(), 3);
        card.addView(body, bodyLp);

        LinearLayout actions = Ui.row(getContext()); actions.setGravity(Gravity.CENTER_VERTICAL);
        TextView cancel = Ui.text(getContext(), "取消", 11.2f, Ui.TEXT_2, true);
        cancel.setGravity(Gravity.CENTER);
        Ui.applyRipple(cancel, Color.argb(30, 154, 182, 221));
        actions.addView(cancel, new LinearLayout.LayoutParams(0, Ui.dp(getContext(), 36), 1f));
        TextView allow = Ui.text(getContext(), "请稍候…", 11.3f, Color.WHITE, true);
        allow.setGravity(Gravity.CENTER);
        allow.setPadding(Ui.dp(getContext(), 12), 0, Ui.dp(getContext(), 12), 0);
        GradientDrawable fill = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.rgb(78, 124, 204), Color.rgb(111, 77, 196)});
        fill.setCornerRadius(Ui.dp(getContext(), 12));
        allow.setBackground(fill);
        allow.setEnabled(false);
        allow.setAlpha(.54f);
        actions.addView(allow, Ui.lp(-2, Ui.dp(getContext(), 36)));
        LinearLayout.LayoutParams actionLp = Ui.lp(-1, -2); actionLp.topMargin = Ui.dp(getContext(), 6);
        card.addView(actions, actionLp);
        permissionAcceptButton = allow;

        cancel.setOnClickListener(v -> {
            if (pendingPermissionCard != null) clearPermissionPrompt();
        });
        allow.setOnClickListener(v -> {
            if (!allow.isEnabled()) return;
            Runnable pending = pendingPermissionAction;
            clearChoice();
        clearPermissionPrompt();
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            if (pending != null) pending.run();
        });

        int maxCard = Math.min(Ui.dp(getContext(), 304),
                getResources().getDisplayMetrics().widthPixels - Ui.dp(getContext(), 42));
        LinearLayout.LayoutParams lp = Ui.lp(maxCard, -2);
        lp.topMargin = Ui.dp(getContext(), 6);
        lp.leftMargin = Ui.dp(getContext(), 4);
        messages.addView(card, lp);
        pendingPermissionCard = card;
        if (!SpringMotion.isReducedMotion()) {
            card.setAlpha(0f); card.setTranslationY(Ui.dp(getContext(), 9));
            card.animate().alpha(1f).translationY(0f).setDuration(260L).setInterpolator(SpringMotion.SOFT).start();
        }
    }

    /** Enable action only after the current Agent turn has finished, preventing overlapping calls. */
    public void markPermissionPromptReady() {
        if (pendingPermissionCard == null || permissionAcceptButton == null) return;
        permissionAcceptButton.setText(permissionAcceptLabel);
        permissionAcceptButton.setEnabled(true);
        permissionAcceptButton.animate().alpha(1f).setDuration(180L).start();
    }

    public void clearPermissionPrompt() {
        pendingPermissionAction = null;
        permissionAcceptLabel = null;
        permissionAcceptButton = null;
        if (pendingPermissionCard == null) return;
        pendingPermissionCard.animate().cancel();
        try { messages.removeView(pendingPermissionCard); } catch (Exception ignored) { }
        pendingPermissionCard = null;
    }

    private static String compact(String value, int max) {
        String clean = value == null ? "" : value.replaceAll("\\s+", " ").trim();
        return clean.length() <= max ? clean : clean.substring(0, max) + "…";
    }

    public void setListening(boolean listening) {
        this.listening = listening;
        orb.setPhase(listening ? AgentOrbView.Phase.LISTENING : AgentOrbView.Phase.IDLE);
        subtitle.setText(listening ? "Listening…" : "Listen · Discover · Act");
        mic.setBackground(listening ? Ui.tintedGlass(Ui.CYAN, 23, getContext()) : Ui.contentSurface(23, getContext()));
    }
    public void setVoiceLevel(float level) { orb.setInputLevel(level); }

    private void addWelcome() {
        addBubble("我可以直接读取你的 Lunaxy 听歌记忆、搜索曲库、管理歌单和接下来播放。试试：**按我最近口味找 5 首 R&B，加入接下来播放。**", false);
    }

    private View suggestionStrip(Context context) {
        HorizontalScrollView hsv = new HorizontalScrollView(context);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setClipToPadding(false);
        LinearLayout row = Ui.row(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        String[] labels = {"分析最近常听", "给我 5 首 R&B", "加入接下来播放", "创建一个夜晚 R&B 歌单"};
        for (int i = 0; i < labels.length; i++) {
            final String label = labels[i];
            TextView chip = Ui.pill(context, label, i == 1 ? Ui.PURPLE : Ui.CYAN);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(Ui.dp(context, 12), 0, Ui.dp(context, 12), 0);
            chip.setOnClickListener(v -> { if (!busyWithTurn()) { setInputText(label); submit(); } });
            LinearLayout.LayoutParams lp = Ui.lp(-2, Ui.dp(context, 34));
            if (i > 0) lp.leftMargin = Ui.dp(context, 7);
            row.addView(chip, lp);
        }
        TextView preferences=Ui.pill(context,"推荐偏好",Ui.PURPLE);
        preferences.setGravity(Gravity.CENTER);
        preferences.setOnClickListener(v->manageFeedback());
        LinearLayout.LayoutParams prefsLp=Ui.lp(-2,Ui.dp(context,34));prefsLp.leftMargin=Ui.dp(context,7);
        row.addView(preferences,prefsLp);
        hsv.addView(row);
        return hsv;
    }

    /** User is a compact bubble; assistant is cardless and may expose real Song links. */
    private void addBubble(String text, boolean user) { addBubble(text, user, true); }
    private void addBubble(String text, boolean user, boolean animate) { addBubbleView(text, user, animate); }
    private TextView addBubbleView(String text, boolean user, boolean animate) {
        if (text == null || text.trim().isEmpty()) return null;
        LinearLayout line = Ui.row(getContext());
        line.setGravity(user ? Gravity.RIGHT : Gravity.LEFT);
        TextView bubble = Ui.text(getContext(), user ? text.trim() : "", user ? 13.2f : 13.5f, Ui.TEXT, false);
        if (!user) {
            // Selection must be configured before LinkMovementMethod. R10 did it afterwards,
            // which replaced the movement method on some Android builds and made song links inert.
            bubble.setTextIsSelectable(true);
            MarkdownRenderer.apply(bubble, text.trim());
            boolean hasSongLinks = applySongLinks(bubble);
            if (hasSongLinks) {
                // Link taps take priority for answers containing playable songs. Other answers remain selectable.
                bubble.setTextIsSelectable(false);
                bubble.setMovementMethod(LinkMovementMethod.getInstance());
                bubble.setLinksClickable(true);
                bubble.setClickable(true);
            }
        } else {
            bubble.setTextIsSelectable(false);
            bubble.setOnLongClickListener(v -> {
                showMessageActions(v, text.trim());
                return true;
            });
        }
        bubble.setLineSpacing(Ui.dp(getContext(), 2), 1f);
        bubble.setPadding(user ? Ui.dp(getContext(), 13) : Ui.dp(getContext(), 5), Ui.dp(getContext(), 9),
                user ? Ui.dp(getContext(), 13) : Ui.dp(getContext(), 5), Ui.dp(getContext(), 9));
        if (user) bubble.setBackground(Ui.tintedGlass(Ui.CYAN, 22, getContext()));
        else bubble.setBackgroundColor(Color.TRANSPARENT);
        LinearLayout.LayoutParams bubbleParams = Ui.lp(-2, -2);
        bubbleParams.leftMargin = user ? Ui.dp(getContext(), 54) : 0;
        bubbleParams.rightMargin = user ? 0 : Ui.dp(getContext(), 12);
        line.addView(bubble, bubbleParams);
        LinearLayout.LayoutParams lp = Ui.lp(-1, -2);
        lp.topMargin = Ui.dp(getContext(), user ? 8 : 5);
        messages.addView(line, lp);
        if (!animate) return bubble;
        line.setAlpha(0f);
        line.setScaleX(.988f);
        line.setScaleY(.988f);
        line.setTranslationY(Ui.dp(getContext(), 6));
        line.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                .setDuration(250L).setInterpolator(SpringMotion.SOFT).start();
        return bubble;
    }

    /**
     * Turns song titles already returned by Lunaxy search/recommendation tools into subtle
     * underlined direct-play actions. It never asks Agnes for another turn and never changes Tool Calling.
     */
    private boolean applySongLinks(TextView view) {
        if (view == null || songCandidates.isEmpty()) return false;
        CharSequence sequence = view.getText();
        if (!(sequence instanceof Spannable)) return false;
        Spannable span = (Spannable) sequence;
        String rendered = sequence.toString();
        String lower = rendered.toLowerCase(Locale.ROOT);
        boolean installed = false;
        for (Song song : songCandidates) {
            if (song == null || song.title == null) continue;
            String title = song.title.trim();
            if (title.length() < 2) continue;
            String needle = title.toLowerCase(Locale.ROOT);
            int from = 0;
            while (from < lower.length()) {
                int start = lower.indexOf(needle, from);
                if (start < 0) break;
                int end = start + needle.length();
                // A known playable Song owns this title interaction. If the model happened to
                // format the title as a web Markdown link, remove only that URL action first.
                URLSpan[] existingUrls = span.getSpans(start, end, URLSpan.class);
                for (URLSpan urlSpan : existingUrls) span.removeSpan(urlSpan);
                ClickableSpan[] existingClicks = span.getSpans(start, end, ClickableSpan.class);
                if (existingClicks.length == 0) {
                    final Song target = song;
                    span.setSpan(new ClickableSpan() {
                        @Override public void onClick(View widget) {
                            widget.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                            if (callbacks != null) callbacks.onPlaySongLink(target);
                        }
                        @Override public void updateDrawState(TextPaint ds) {
                            // Song actions should read like native editorial text, not a web URL:
                            // preserve the surrounding text color/weight and add only a light underline.
                            ds.setUnderlineText(true);
                        }
                    }, start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    installed = true;
                }
                from = end;
            }
        }
        if (installed) {
            view.setMovementMethod(LinkMovementMethod.getInstance());
            view.setLinksClickable(true);
            view.setHighlightColor(AppearanceSystem.isLight()
                    ? Color.argb(22, 0, 0, 0)
                    : Color.argb(28, 255, 255, 255));
        }
        return installed;
    }

    private void scheduleKeyboardSync(){
        if(keyboardSyncPending||!isAttachedToWindow())return;
        keyboardSyncPending=true;
        postOnAnimation(keyboardSyncFrame);
    }

    /** Keeps the floating composer above the IME while the transcript remains behind it. */
    private void syncKeyboardInset() {
        if (!isAttachedToWindow()) return;
        Rect visible = keyboardVisibleFrame;
        getWindowVisibleDisplayFrame(visible);
        View rootView = getRootView();
        int full = rootView == null ? getHeight() : rootView.getHeight();
        if (full <= 0) return;
        int hidden = Math.max(0, full - visible.bottom);
        int threshold = Math.max(Ui.dp(getContext(), 120), Math.round(full * .16f));
        int keyboard = hidden > threshold ? hidden : 0;
        boolean open = keyboard > 0;
        int[] dockLocation = keyboardDockLocation;
        bottomDock.getLocationOnScreen(dockLocation);
        float unshiftedBottom = dockLocation[1] + bottomDock.getHeight() - bottomInset - bottomDock.getTranslationY();
        float overlap = open ? Math.max(0f, unshiftedBottom - visible.bottom + Ui.dp(getContext(), 8)) : 0f;
        float targetY = -overlap;
        if (keyboard != lastKeyboardInset) {
            lastKeyboardInset = keyboard;
            setSuggestionsForIme(open);
        }
        // Retarget only for new geometry. During an active animation the current translation
        // is not its destination, and should not repeatedly restart the same IME transition.
        if (Float.isNaN(lastDockTargetY)||Math.abs(lastDockTargetY-targetY)>.5f) {
            lastDockTargetY=targetY;
            bottomDock.animate().cancel();
            bottomFog.animate().cancel();
            latestJump.animate().cancel();
            if (SpringMotion.isReducedMotion()) {
                bottomDock.setTranslationY(targetY);
                bottomFog.setTranslationY(targetY);
                latestJump.setTranslationY(targetY);
            } else {
                bottomDock.animate().translationY(targetY).setDuration(280L).setInterpolator(SpringMotion.SOFT).start();
                bottomFog.animate().translationY(targetY).setDuration(280L).setInterpolator(SpringMotion.SOFT).start();
                latestJump.animate().translationY(targetY).setDuration(280L).setInterpolator(SpringMotion.SOFT).start();
            }
        }
        int paddingTop = topInset + Ui.dp(getContext(), 82);
        int dockClearAt = bottomDock.getHeight() + Ui.dp(getContext(), 8);
        int paddingBottom = dockClearAt + Math.round(overlap);
        if (scroll.getPaddingTop() != paddingTop || scroll.getPaddingBottom() != paddingBottom)
            scroll.setPadding(0, paddingTop, 0, paddingBottom);
        AgentChoicePanel visibleChoice=choicePanel!=null?choicePanel:retiringChoicePanel;
        // The first animation tick can precede this padding change. Catch up
        // before drawing the glass instead of waiting for another vsync.
        if(visibleChoice!=null)syncChoicePosition();
        // The card owns its own light-mist backdrop. Don't resize the edge
        // blur to cover the same pixels or capture a second full-height layer.
        updateFogBounds(paddingTop,visibleChoice==null?dockClearAt:dockClearAt-visibleChoice.getHeight()
                +(keyboard>0?0:Ui.dp(getContext(),44)));
        if (followLatest) scheduleFollowLatest();
        else updateLatestJumpVisibility();
    }

    private void updateFogBounds(int topClearAt, int bottomClearAt) {
        headerFog.setClearAtPx(topClearAt);
        bottomFog.setClearAtPx(bottomClearAt);
    }

    private void setSuggestionsForIme(boolean keyboardOpen) {
        if(choicePanel!=null||retiringChoicePanel!=null){suggestions.animate().cancel();suggestions.setVisibility(GONE);return;}
        suggestions.animate().cancel();
        if (keyboardOpen) {
            if (suggestions.getVisibility() != VISIBLE) return;
            suggestions.animate().alpha(0f).translationY(Ui.dp(getContext(), 5)).setDuration(120L).withEndAction(() -> {
                if (lastKeyboardInset > 0) suggestions.setVisibility(GONE);
            }).start();
        } else {
            suggestions.setVisibility(VISIBLE);
            suggestions.setAlpha(0f);
            suggestions.setTranslationY(Ui.dp(getContext(), 5));
            suggestions.animate().alpha(1f).translationY(0f).setDuration(190L).setInterpolator(SpringMotion.SOFT).start();
        }
    }

    @Override protected void onDetachedFromWindow() {
        dismissFeedback();
        removeChoiceLayers(true);
        removeCallbacks(keyboardSyncFrame);
        keyboardSyncPending=false;lastDockTargetY=Float.NaN;
        stopAnswerReveal(true);
        dismissMessageActions();
        try {
            if (getViewTreeObserver().isAlive()) getViewTreeObserver().removeOnGlobalLayoutListener(keyboardListener);
        } catch (Exception ignored) { }
        super.onDetachedFromWindow();
    }

    public static String toolDisplayName(String name, String args) {
        return friendlyTool(name, args);
    }

    private static String friendlyTool(String name, String receiptOrArgs) {
        if ("edit_play_queue".equals(name) && receiptOrArgs != null) {
            try {
                if ("play_at".equals(new JSONObject(receiptOrArgs).optString("action"))) return "播放队列指定位置";
            } catch (Exception ignored) {}
        }
        return friendlyTool(name);
    }

    private static String friendlyTool(String name) {
        if ("propose_playlist_pick".equals(name)) return "核对选歌方案";
        if ("get_recent_listens".equals(name)) return "读取最近常听";
        if ("get_taste_profile".equals(name)) return "分析口味画像";
        if ("get_personalized_recommendations".equals(name)) return "生成私人雷达";
        if ("search_music_catalog".equals(name)) return "搜索 Lunaxy 曲库";
        if ("search_by_lyric".equals(name)) return "根据歌词找歌";
        if ("find_similar_songs".equals(name)) return "寻找相似歌曲";
        if ("build_smart_queue".equals(name)) return "生成智能播放队列";
        if ("audit_playlist".equals(name)) return "检查歌单重复曲目";
        if ("get_taste_memory".equals(name)) return "读取长期偏好";
        if ("update_taste_preference".equals(name)) return "保存音乐偏好";
        if ("search_music_memory".equals(name)) return "检索音乐记忆";
        if ("remember_music_preference".equals(name)) return "保存音乐偏好";
        if ("update_music_memory".equals(name)) return "修改音乐记忆";
        if ("forget_music_memory".equals(name)) return "删除音乐记忆";
        if ("get_recent_actions".equals(name)) return "读取操作历史";
        if ("undo_last_music_action".equals(name)) return "撤销音乐操作";
        if ("get_sleep_timer".equals(name)) return "读取睡眠定时";
        if ("set_sleep_timer".equals(name)) return "设置睡眠定时";
        if ("get_listening_mode".equals(name)) return "读取听歌模式";
        if ("set_listening_mode".equals(name)) return "切换听歌模式";
        if ("get_favorites".equals(name)) return "读取本机收藏";
        if ("add_to_favorites".equals(name)) return "加入收藏";
        if ("play_selected_track".equals(name)) return "播放已选歌曲";
        if ("play_music".equals(name)) return "寻找并播放";
        if ("get_now_playing".equals(name)) return "读取正在播放";
        if ("playback_control".equals(name)) return "控制播放器";
        if ("web_search".equals(name)) return "联网搜索";
        if ("open_external_browser".equals(name)) return "打开外部浏览器";
        if ("list_playlists".equals(name)) return "读取歌单列表";
        if ("get_playlist".equals(name)) return "读取歌单内容";
        if ("create_playlist".equals(name)) return "创建歌单";
        if ("rename_playlist".equals(name)) return "重命名歌单";
        if ("delete_playlist".equals(name)) return "删除歌单";
        if ("add_songs_to_playlist".equals(name)) return "加入歌曲到歌单";
        if ("remove_songs_from_playlist".equals(name)) return "从歌单移除歌曲";
        if ("reorder_playlist".equals(name)) return "调整歌单顺序";
        if ("get_play_queue".equals(name)) return "读取播放队列";
        if ("add_to_queue".equals(name)) return "加入接下来播放";
        if ("edit_play_queue".equals(name)) return "编辑播放队列";
        if ("play_playlist".equals(name)) return "切换并播放歌单";
        return "音乐工具";
    }
}
