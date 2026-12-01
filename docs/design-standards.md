# V92.9.2 Design Standards

Lunaxy keeps its dark-space identity and expressive album-driven visuals while applying Apple-fluid interaction principles: immediate touch acknowledgement, visible intermediate states, direct manipulation, spatially consistent navigation, interruption/redirection from the current presentation, selective glass hierarchy and accessibility fallbacks.

## Navigation

Root Tabs are a left-to-right spatial strip; cross-tab navigation is lateral with opaque adjacent pages, same-tab depth navigation is push/pop. The nav selection carrier derives its position from real Tab bounds. Existing Mini→Full and vinyl direct-manipulation behaviors are protected rather than replaced.

## Moonlight

Moonlight is a purpose-built light system, not a color inversion. Content starts from paper-white surfaces; album/brand color appears as restrained tint, edge or semantic control identity. Dark-only glass/shaders must provide a light branch before being reused. Secondary controls must stay readable and chromatic rather than collapsing into neutral grey.

## Contextual controls

Related visual settings may share a segmented contextual control (`卡片 | 主题`) when they belong to the same section. A segmented action is not a fake persistent navigation Tab: each segment acknowledges touch immediately and opens its own contextual surface.

## Player motion

Player micro-interactions describe action semantics: direction for previous/next, state rotation for play mode, lift/pop for queue/add/lyric actions, existing morphs for favorite and play/pause, direct feedback for SeekBar. Autonomous micro-interactions are short and cancellable; repeated input retargets from current presentation state. Reduced Motion preserves the state acknowledgement with minimal alpha/scale change.
