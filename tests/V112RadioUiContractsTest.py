"""V112: radio player visual and interaction contracts; run from any working directory."""
from pathlib import Path
import re
root=Path(__file__).resolve().parents[1]
app=root/'app/src/main/java/com/xingyu/music'
view=(app/'ui/PrivateRadioDeckView.java').read_text(encoding='utf-8')
main=(app/'MainActivity.java').read_text(encoding='utf-8')
build=(root/'app/build.gradle.kts').read_text(encoding='utf-8')
expect={
 'Full-screen starfield without radio-owned opaque background': 'setBackgroundColor(Color.TRANSPARENT)' in view,
 'Title and artist below cover stack': view.index('content.addView(stage, stageLp)') < view.index('content.addView(title, titleLp)'),
 'Top-right index': 'position.setText("第 " + (index+1) + " 首")' in view,
 'Centered transport trio': 'controls.setGravity(Gravity.CENTER)' in view and 'controls.addView(favoriteButton' not in view,
 'Favorite above progress': view.index('favorRow.addView(favoriteButton') < view.index('timeline.addView(seek'),
 'No preload chatter': '已预载下一批唱片' not in view,
 'Cover-based dynamic color': 'ImageLoader.load(song.coverUrl, art' in view and 'playButton.setBackground(Ui.primaryFill' in view and 'seek.setProgressTintList' in view,
 'Shared album flip': 'ArtworkFlipView' in view and 'card.flip.showLyrics(open)' in view,
 'Shared scrolling lyric UI': 'LyricGestureScrollView' in view and 'LyricLineView' in view and 'LyricParser.characterProgress' in view,
 'Lyric gesture seeks correct song': 'onLyricSeek(card.song' in view and 'seekPrivateRadioLyric' in main,
 'Async stale callback rejected': 'active != card || !active.song.key().equals(card.song.key())' in view,
 'Original deck prefetch and spring motion': 'LOOKAHEAD = 4' in view and 'SpringMotion.SOFT' in view and 'SpringMotion.TAB_PAGE' in view,
 'Existing radio feed stays wired': 'PrivateRadioFeedV110.nextBatch(' in main,
 'Daily recommendation entry retained': 'openDailyRecommendations(true)' in main,
 'Stable identity preserved': 'applicationId = "com.xingyu.music"' in build if any(v in build for v in ('112-stable','113-stable','114-stable','115-stable','116-stable','117-stable','119-stable')) else 'applicationId = "com.xingyu.music.beta1"' in build,
}
for label,value in expect.items():
 assert value,label
print(f'PASS {len(expect)} V112 radio player contracts')
