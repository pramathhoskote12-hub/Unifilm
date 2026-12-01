# Human-made vs AI-generated websites: what actually differs

Notes I put together before restyling UniFilm. The goal was to work out *why* a lot of
sites built with AI tools look the same, and what a person designing by hand tends to do
differently, so the UniFilm redesign could lean on the second list.

None of these is proof on its own. A human can pick a purple gradient too. It's the
*stack* of defaults that gives a site away.

## Why AI-built sites converge

Code models learn from the same pile of starter templates, Tailwind examples and
Next.js/Vercel demos, so when nobody gives them a direction they fall back on the average
of that pile. A March 2026 Microsoft Research paper on "design homogenization in web vibe
coding" makes the same point: generation is so easy that people accept the default
output instead of making choices, and everything drifts toward one look.

## The common AI tells

| Area | What the default looks like |
|---|---|
| Colour | Purple/indigo to blue gradients (Tailwind `indigo-500`, `violet-600`), or near-black backgrounds with one neon accent and glows. |
| Type | Inter (or another neutral geometric sans) for everything: headings, buttons, body. One weight jump between heading and text. |
| Shape | `rounded-2xl` on every box, soft blurred drop shadows, glassy/blurred panels. |
| Layout | Centred hero, three equal feature cards with an icon on top, a stats row of four identical "big number + small label" tiles, bento grids, then testimonials and a CTA. |
| Icons | Emoji or a generic icon set dropped in front of every label. |
| Motion | Everything fades/slides in on scroll, hover lifts every card by 2px. |
| Copy | Could sit on any product: "Discover", "Seamless", "Unlock", "Your journey". Numbers that don't mean anything. Lots of em dashes. |
| Placeholders | "Movie 1, Movie 2", lorem ipsum, buttons that don't do anything yet. |

## What hand-made sites tend to do instead

1. **Pick a point of view first.** The look comes from the subject. A film club site can
   borrow from cinema tickets, printed programmes and marquee lettering instead of from a
   SaaS dashboard.
2. **Fewer, more specific colours.** Usually a paper/ink pair plus one or two accents that
   *mean* something (here: red = the club / actions, mustard = highlights and votes).
   No gradients unless there's a reason.
3. **Typography with character.** A display face used sparingly for big moments, a
   readable text face for body, and often a mono face for "data" like years and scores.
   Sizes vary a lot more than the two-step AI scale.
4. **Hard decisions about shape.** Square-ish corners, real borders, flat or hard offset
   shadows. Not every box is a card.
5. **Uneven, content-led layout.** Things get the space they need. A headline can be
   huge, a sidebar can be narrow, a list can just be a list. Not everything is a grid of
   equal tiles.
6. **Text instead of icons** when the word is clearer. Emoji only where a person would
   actually type one.
7. **Copy written for the actual audience.** "What should we screen in December?" beats
   "Discover trending content".
8. **Small imperfect touches** that show someone cared: a slightly rotated sticker, a
   dashed "tear here" line, a footer note about who made it.
9. **Everything on the page works.** No dummy sections. If a feature isn't built, it isn't
   shown.
10. **Restraint with motion.** One or two transitions where they help (opening a menu),
    and respect for `prefers-reduced-motion`.

## How this was applied to UniFilm

- Dropped the near-black + neon green + glow look for a **warm paper and ink** palette
  with a **cinema-seat red** accent and a **mustard** highlight.
- **Anton** for the logo and big titles (marquee/poster feel), **IBM Plex Sans** for
  text and **IBM Plex Mono** for years, scores and counts (ticket-stub feel).
- 2px ink borders, 3px corners, hard offset shadows instead of blurred ones.
- Home page: the fake "Movie 1" carousel and dummy podium were replaced with a real
  scrolling **film strip of this week's trending movies** and a working **monthly pick
  vote** for the film club.
- Profile: the four identical stat tiles became one plain sentence of stats; the gradient
  hero and glow are gone; emoji in labels replaced with words.
- Copy rewritten to sound like the film club, not a product page.
- Added a small footer saying who built it, because student projects should.

## Sources

- [How to detect AI slop in your design (ux-skill wiki)](https://github.com/Laith0003/ux-skill/wiki/How-to-detect-AI-slop-in-your-design)
- [Anti AI slop ban list (ux-skill wiki)](https://github.com/Laith0003/ux-skill/wiki/Anti-AI-slop-ban-list)
- [Why every AI-built website looks the same: blame Tailwind's indigo-500 (DEV)](https://dev.to/alanwest/why-every-ai-built-website-looks-the-same-blame-tailwinds-indigo-500-3h2p)
- [How to fix the AI-generated look in your frontend (DEV)](https://dev.to/alanwest/how-to-fix-the-ai-generated-look-in-your-frontend-1ahh)
- [Why every AI-generated template looks the same (DEV)](https://dev.to/binbreeze/why-every-ai-generated-template-looks-the-same-and-how-im-fighting-it-3lo2)
- [The AI purple problem (Indie Hackers)](https://www.indiehackers.com/post/the-ai-purple-problem-why-every-ai-brand-looks-the-same-6cb0aa2a02)
- [AI slop fonts and gradients: the tells (925 Studios)](https://www.925studios.co/blog/ai-slop-design-tells)
- [Interrogating Design Homogenization in Web Vibe Coding (arXiv, 2026)](https://arxiv.org/html/2603.13036v1)
- [Hacker News discussion on AI design tells](https://news.ycombinator.com/item?id=49290499)
