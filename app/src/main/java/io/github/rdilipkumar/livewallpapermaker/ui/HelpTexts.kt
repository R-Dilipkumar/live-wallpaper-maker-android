package io.github.rdilipkumar.livewallpapermaker.ui

/** What each option does, shown when its (?) is tapped. Plain words, a few lines each. */
object Help {
  // ---- Layers tab ----
  const val LAYERS = "Your wallpaper is a stack of layers, like sheets of glass. The top of the list is in front. " +
    "Tap a layer to pick it, then use Edit, Effects and Motion to change it."
  const val ADD_LAYER = "Photo, GIF or video: your own media. 3D photo: cuts the person or pet out of a photo so it floats. " +
    "Empty media slot: a placeholder to fill later. Gradient: smooth colours. Particles: snow, rain, stars and more. Text / clock: live time, date or your words."
  const val EDIT_PHOTO = "Opens the photo editor: crop and turn, erase parts, pick parts out into their own layers, tidy the edges, and fill gaps."

  // ---- Edit tab ----
  const val LAYER_NAME = "Only for you, to find layers in the list."
  const val FIT = "How the picture fills the screen.\n• Show all, blurred edges: the whole picture, with a blurred copy of itself where it doesn't reach.\n" +
    "• Fill, cut the edges: covers the whole screen and trims what sticks out. Move or crop it to choose what shows.\n" +
    "• Squash to fit: the whole picture, squeezed to the screen's shape.\n• Show all, plain edges: the whole picture with empty bands."
  const val CROP_CLIP = "Cuts the edges off this video. Drag the corners or sides, or pick a shape. The video itself isn't changed, so you can crop again any time."
  const val PLAYBACK_SPEED = "Plays this video slower or faster. The loop stays seamless."
  const val TRIM_LOOP = "Choose another part of the clip or another way to join its end to its start."
  const val GRADIENT = "Up to four colours that blend into each other. Tap a dot to change its colour; + and − add or remove one."
  const val GRADIENT_RADIAL = "Round: colours spread out from the middle instead of across the screen."
  const val GRADIENT_ANGLE = "Which way the colours run across the screen."
  const val GRADIENT_FLOW = "Makes the colours slowly flow. Off keeps it still (uses no battery)."
  const val PARTICLES = "Lots of small moving things drawn by the graphics chip, with no video needed: snow, rain, bokeh, stars, fireflies, bubbles, " +
    "shooting stars, embers, petals. To keep them to one spot (embers round a sword), make the layer smaller in Position."
  const val PARTICLE_AMOUNT = "How many there are at once."
  const val PARTICLE_SIZE = "How big each one is."
  const val PARTICLE_SPEED = "How fast they move. 0 freezes them in place."
  const val PARTICLE_WIND = "Pushes them sideways. Left of the middle blows left, right of it blows right."
  const val PARTICLE_STRENGTH = "How see-through they are. Lower is more subtle."
  const val PARTICLE_GRAVITY = "Tilting the phone makes them drift that way, like real snow in a snow globe."
  const val TEXT = "Type anything. Words in {curly brackets} are live: they change by themselves (the time, the date, the battery level and so on)."
  const val TEXT_SIZE = "Height of the letters, as a share of the screen height."
  const val TEXT_FONT = "The letter style. \"Font file…\" lets you use a TTF or OTF font you have on the phone."
  const val TEXT_SHADOW = "A soft dark shadow behind the letters, so they stay readable on bright pictures."
  const val TEXT_OUTLINE = "A line around each letter. Thicker is bolder; pick its colour below."
  const val SHAPE = "Cuts the layer into a shape.\n• Circle, Rounded, Heart, Star: frame the picture in that shape.\n• Soft edges: fades all four " +
    "sides.\n• Fade top / Fade bottom: fades one side away."
  const val SOFT_EDGE = "How gently the shape's edge fades. 0 is a sharp cut."
  const val POSITION = "Where the layer sits and how big it is. You can also drag, pinch and twist it in the preview."
  const val POS_X = "Moves the layer left or right, as a share of the screen width."
  const val POS_Y = "Moves the layer up or down, as a share of the screen height."
  const val POS_SIZE = "Makes the layer bigger or smaller. 1.00x is its normal size."
  const val POS_WIDTH = "Squeezes or stretches only the width. 100% keeps the true proportions."
  const val POS_HEIGHT = "Squeezes or stretches only the height. 100% keeps the true proportions."
  const val POS_TURN = "Turns the layer around its middle."
  const val OPACITY = "How solid the layer is. 0% is invisible."
  const val BLEND = "How this layer mixes with the ones behind it.\n• Normal: covers them.\n• Add: brightens, great for light, fire and sparks.\n" +
    "• Screen: brightens more gently; black disappears.\n• Multiply: darkens; white disappears."

  // ---- Effects tab ----
  const val LOOKS = "Ready-made mixes of the settings below. Pick one, then fine-tune it."
  const val BRIGHTNESS = "Lighter or darker."
  const val CONTRAST = "Bigger or smaller difference between light and dark parts."
  const val SATURATION = "Stronger or weaker colours. 0 is black and white."
  const val TEMPERATURE = "Warmer adds orange like evening sun, cooler adds blue like shade. The brightness stays the same."
  const val HUE = "Shifts every colour around the colour wheel (blue becomes purple, red becomes orange and so on)."
  const val TINT = "Washes the picture with one colour. Tap the dot to choose it."
  const val BLUR = "Softens the picture. A blurred background makes the layers in front stand out."
  const val VIGNETTE = "Darkens the corners to draw the eye to the middle."
  const val GRAIN = "Adds film grain. It moves along with moving pictures and stays put on still ones."
  const val PIXELATE = "Turns the picture into big square pixels, like an old game."
  const val COLOUR_SPLIT = "Shifts the red and blue parts apart, for a glitchy 3D-glasses look."
  const val WAVE = "Makes the picture ripple like water or heat haze. It animates."
  const val WAVE_SPEED = "How fast the ripples move."
  const val OUTLINE = "A line or glow around the shape of see-through pictures, like cut-outs, stickers and text. On a photo without see-through parts " +
    "it only shows at the photo's edges."
  const val OUTLINE_SOFT = "0: a crisp sticker border. 100%: a soft glow."
  const val SHADOW = "A soft shadow under the shape of a cut-out, so it seems to float above the layers behind."
  const val SHADOW_TILT = "The shadow slides the other way when you tilt the phone, as if a lamp hangs above it."

  const val EDGES = "When parallax or motion moves a full-screen picture, its edge could show.\n• Keep size: the picture stays exactly as big as it is, and the thin strip past its edge is a mirror image of the picture (hard to notice).\n" +
    "• Zoom in: the picture is enlarged just enough that no edge ever shows. Stronger depth means more zoom."
  const val ALL_OPTIONS = "Off: only the main settings, to keep things simple. On: every setting (positions, blend modes, keyframes, scene rules and more)."
  const val PREVIEW_SIZE = "Make the live preview smaller, bigger or full screen. You can also drag the bar under it. Everything you change shows in the " +
    "preview straight away."

  // ---- Sandbox ----
  const val REACTIONS = "Make this layer react to the phone, like a toy. Each reaction says: when something changes (the tilt, the page you swipe to, the " +
    "time of day), change this layer (fade, grow, turn, move, blur, colour). Mix as many as you like."
  const val REACT_INPUT = "What the layer watches, and between which two values the change happens. Past either end it stays at that end's value."
  const val REACT_OUTPUT = "What changes on the layer, from its start value to its end value. Size and opacity multiply the layer's own; turn, move, blur, " +
    "brightness and colour add to it."
  const val TILT_SCENES = "Like a hologram card: tilting the phone shows other scenes. Upright shows the first scene; tilt a bit for the second, more for " +
    "the third, and so on. Make each scene in the scene list above."
  const val TILT_WAY = "Further = next: tilting either way moves on through the scenes, the further the later. Left to right: full left is the first " +
    "scene, upright the middle, full right the last."
  const val TILT_AXIS = "Sideways: turn the phone like a card around its long side. Forward / back: tip the top towards or away from you."
  const val TILT_ANGLE = "How far you tilt to reach the last scene. Small is quick to switch; large needs a big tilt."
  const val TILT_SOFT = "Snap: changes at once at each step. Higher: the scenes blend into each other while you tilt."
  const val TILT_LOOK = "How one scene turns into the next while you tilt: fade, dissolve, wipe, circle, slide, zoom, blur, 3D flip or cube."
  const val TILT_TRY = "Moves the preview as if you tilted the phone. Real tilt works too while \"Play as wallpaper\" is on."
  const val DEPTH_LEVEL = "How much this layer moves when you tilt or swipe. Give back layers less and front layers more for a 3D look."

  const val BRING_TO_LIFE = "Turn a still picture into a live wallpaper: make painted parts move (an aura flowing, chimes swaying, stars twinkling), or add " +
    "moving things over the whole picture (shooting stars, embers, petals, snow)."
  const val LIVE_AREAS = "Paint a part of the photo with the brush, lasso or magic wand, then choose how it moves. Up to 4 parts per photo. Tune speed and " +
    "strength here while watching the preview."
  const val LIVE_KIND = "• Flowing: streams one way, for aura, smoke, water, clouds.\n• Swaying: swings gently from its top, for chimes, leaves, " +
    "lanterns.\n• Shimmering: wavers like heat haze or magic.\n• Glowing: pulses brighter and dimmer.\n• Twinkling: its bright spots " +
    "sparkle, for stars and city lights."
  const val LIVE_DIRECTION = "Which way it flows on the screen. Up suits aura, flames and smoke; sideways suits clouds and rivers."
  const val LIVE_SPEED = "How fast it moves."
  const val LIVE_AMOUNT = "How much it moves. Small is more natural."
  const val ENERGY = "• Battery saver: 30 frames a second (up to 40 while you tilt or swipe), and once the phone lies still for 20 seconds " +
    "the animation rests until you touch, tilt or unlock.\n• Balanced: your Smoothness setting, and smooth 60 while you tilt or swipe.\n" +
    "• Smooth: 60 frames a second for everything.\nStill scenes are only redrawn when something changes. If they use tilt, the motion sensor stays on while you can see them."

  // ---- Motion tab ----
  const val DEPTH = "Layers with different depths slide by different amounts when you swipe home-screen pages or tilt the phone, which looks 3D. Front " +
    "layers should move more."
  const val SWIPE_PARALLAX = "How far this layer slides as you swipe between home-screen pages. Negative slides the other way. Depends on your launcher."
  const val TILT_PARALLAX = "How far this layer moves when you tilt the phone. Negative moves the other way. " +
    "For particles, \"Fall with gravity\" in the Edit tab is a separate tilt effect: turn it off too if they should stay still."
  const val ANIMATION = "A ready-made movement that repeats.\n• Ken burns: slow zoom and pan.\n• Float: bobs up and down.\n• Pulse: grows and shrinks.\n" +
    "• Sway: rocks side to side.\n• Spin: turns round and round (under 50% spins the other way).\n• Breathe: slowly fades out and back in.\n• Drift: wanders around slowly."
  const val ANIM_AMOUNT = "How strong the movement is."
  const val ANIM_CYCLE = "How long one full movement takes. Longer is calmer."
  const val KEYFRAMES = "Your own movement. Each track changes one thing (position, size, turn or opacity) through its keys, over time."
  const val KEY_LOOP = "Loop: starts again from the first key. Ping pong: plays forwards then backwards. Once: plays one time and stops."
  const val KEY_EASING = "How the movement speeds up and slows down between keys. Linear is steady; the others start or end gently."

  // ---- Scenes tab ----
  const val SCENES = "A wallpaper can hold several scenes (whole pictures). It changes between them on a timer, on unlock, on double-tap, or by time of day."
  const val SCENE_BG = "The colour behind all the layers of this scene."
  const val TRANSITION = "How this scene appears when the wallpaper changes to it: a fade, slide, 3D flip, cube turn, circle reveal and more."
  const val TRANSITION_DURATION = "How long the change takes."
  const val TRANSITION_DIRECTION = "Which way the slide, push, wipe, flip or cube moves."
  const val WHEN_SCENE = "Rules for when this scene may show. Leave them off and it can show any time."
  const val ONLY_HOURS = "Shows this scene only between these times, for example a night scene from 19:00 to 06:00."
  const val ONLY_CHARGING = "Shows this scene only while the phone is charging."
  const val SHOW_ON = "Lock screen: only when the phone is locked. Home screen: only after unlocking. Both screens: always. Showing on the lock screen " +
    "depends on your phone."
  const val BATTERY_BELOW = "Shows this scene only when the battery is at or below this level, for example a calm, dark scene to save power."
  const val UNLOCK_INTRO = "Plays this scene once every time you unlock the phone, then goes back to the normal scene."
  const val INTRO_LENGTH = "How long the intro plays. \"One loop\" plays its longest video once."
  const val SWITCHING = "How the wallpaper moves on to the next scene."
  const val TIMER = "Moves to the next scene after this much time. Off stays on one scene."
  const val NEXT_UNLOCK = "Moves to the next scene each time you unlock the phone."
  const val NEXT_DOUBLE_TAP = "Double-tap an empty spot on the home screen to move to the next scene. Works on most launchers."
  const val SHUFFLE = "Picks the next scene at random instead of in order."
  const val TRY_PREVIEW = "Pretend it's another time or battery level, to check your scene rules and day colours in the preview."

  // ---- Wallpaper tab ----
  const val TAP_EFFECT = "What happens where you tap an empty spot on the home screen: water ripples, sparkles or a glow. Nothing uses no battery."
  const val TAP_SIZE = "How big the tap effect is."
  const val DAY_COLOURS = "Colours change with the time of day: warm mornings, golden evenings, cool blue nights. Higher is stronger."
  const val FPS = "Frames per second for moving scenes. 30 looks smooth and saves battery; 60 is extra smooth. Still scenes don't redraw at all."
  const val BATTERY_SAVER = "What happens while Battery Saver is on: keep playing, slow down to save power, or pause on the current picture."
  const val SHADE_ZOOM = "Zooms the wallpaper in a little while you pull down the notification shade."

  // ---- Clip import ----
  const val TRIM = "Pick which part of the clip to use. Drag both ends of the bar."
  const val LOOP_STYLE = "How the end of the clip joins its start, so it loops without a jump.\n• Plain: just starts again.\n• Crossfade: blends the end into the start.\n" +
    "• Zoom dissolve: blends with a little zoom.\n• Fade to black: dips to black between loops.\n• Forward & back: plays forwards, then backwards, so it never has to jump."
  const val BLEND_LENGTH = "How long the end and start blend together. Longer is smoother but uses more of the clip."
  const val SMOOTH_FRAMES = "Blends extra frames in between, so choppy clips move more softly. Fast movement can look slightly doubled."
  const val EXTRA_FRAMES = "• As filmed: the video's own frames, up to 30 a second.\n• 60 fps, extra frames: looks at how things move from one frame to the next and draws " +
    "new frames in between. It also evens out videos that stutter. Very fast or tangled movement can still look a little soft."
  const val TURN_LENGTH = "How long the clip takes to slow down before it turns around, and to pick up speed again. Off turns at once."
  const val QUALITY = "720p makes smaller files and uses less battery; 1080p is sharper."
  const val STICKER = "Keeps the GIF's see-through parts, so it can sit on top of other layers like a sticker."

  // ---- Export ----
  const val EXPORT_FORMAT = "Video: sharp MP4 for stories and chats. GIF: smaller and loops everywhere, with fewer colours."
  const val EXPORT_LENGTH = "How many seconds the clip lasts."
  const val EXPORT_DEPTH = "Gently rocks the tilt while recording, so 3D and parallax layers move in the clip."

  // ---- Photo editor ----
  const val PE_CROP = "Cut off the edges you don't want. Drag the corners or sides of the frame, or drag inside it to move it."
  const val PE_ASPECT = "Keeps the frame to this shape. Screen matches your phone's screen, so the photo fills it exactly."
  const val PE_TURN = "Turns the photo a quarter turn, or mirrors it left to right."
  const val PE_ERASE = "Changes what shows in this layer. Erased parts become see-through, so layers behind show through. Nothing is lost: Restore brings " +
    "it back."
  const val PE_ERASE_BRUSH = "Paint over parts to make them see-through."
  const val PE_RESTORE_BRUSH = "Paint over erased parts to bring them back."
  const val PE_MAGIC_ERASE = "Tap a colour to erase it, for example a plain black or white background. Turn off \"Only the touching area\" to erase that colour " +
    "everywhere."
  const val PE_BRUSH_SIZE = "How wide the brush is. Zoom in with two fingers for small details."
  const val PE_SOFTNESS = "0: a sharp-edged brush. Higher: a brush that fades out at its edge, for hair and fur."
  const val PE_TOLERANCE = "How different a colour can be and still count as the same. Low takes only that exact shade; high also takes similar shades."
  const val PE_CONNECTED = "On: only takes the area that touches where you tapped. Off: takes that colour anywhere in the photo."
  const val PE_GHOST = "Shows erased parts faintly, so you can see what to bring back."
  const val PE_SELECT = "Choose a part of the photo to work on: the person, a monster, the sky. The chosen part is tinted. Then use the buttons below on it."
  const val PE_SEL_BRUSH = "Paint over the part you want."
  const val PE_SEL_LASSO = "Draw a loop around the part you want. The inside is chosen when you lift your finger."
  const val PE_SEL_WAND = "Tap the part you want; everything nearby with a similar colour is chosen."
  const val PE_SEL_AUTO = "Finds people, animals and objects for you, on the phone, using Google's cut-out tool. Tap a found part to choose it. Needs Google " +
    "Play services the first time."
  const val PE_SEL_MODE = "Add: grows the choice. Remove: takes away from it, to fix mistakes."
  const val PE_SEL_ALL = "All: chooses the whole photo. None: clears the choice. Swap: chooses everything that wasn't chosen and the other way round."
  const val PE_NEW_LAYER = "Copies the chosen part into a new layer on top, so it can move on its own (with its own depth, motion and effects). Do it once " +
    "per part: the person, then the monster, and what's left is the background."
  const val PE_TAKE_OUT = "Also removes the part from this layer and fills the gap from the surroundings, so there is no double when the layers move apart."
  const val PE_ERASE_SEL = "Makes the chosen part see-through."
  const val PE_KEEP_SEL = "Keeps only the chosen part; everything else becomes see-through."
  const val PE_FILL_SEL = "Removes what's in the chosen part by filling it from its surroundings, for example to remove a small object or fill a gap."
  const val PE_COLOUR_SEL = "Paints the chosen part with one colour, for example to make the background a different colour."
  const val PE_EDGES = "Tidy the edges of what shows in this layer. Each button can be undone."
  const val PE_FEATHER = "Softens the edge so the layer blends into what's behind it."
  const val PE_GROW = "Moves the edge out (positive) or in (negative). In removes a thin leftover rim of the old background."
  const val PE_SMOOTH = "Smooths jagged, stair-step edges."
  const val PE_SNAP = "Lets a rough edge follow the real outline in the photo, for hair, fur and fuzzy edges."
  const val PE_CLEAN = "Removes the thin halo of the old background colour around the edge, for example a dark rim after cutting a person off a black " +
    "background."
  const val PE_PARTS = "The new layers you've taken out of this photo. They're added when you tap Done."
  const val PE_AUTO_SPLIT = "One tap: finds the people, animals and things in the photo, puts each on its own layer, and fills in the background behind them. " +
    "Works after cropping too. Needs Google Play services; if nothing is found, choose the parts yourself in Select."
  const val MAKE_3D = "Opens the photo editor and splits this photo into layers by itself (the subjects in front, the filled-in background behind), with " +
    "depth, so it moves in 3D."
  const val PE_AUTO_DEPTH = "Gives each new layer a bit more depth than the one behind it, so tilting the phone and swiping pages makes the photo look 3D."
  const val PE_BACKGROUND = "What to do with this layer (what's left after taking parts out). Blur makes the parts stand out, like a camera's portrait mode."
}
