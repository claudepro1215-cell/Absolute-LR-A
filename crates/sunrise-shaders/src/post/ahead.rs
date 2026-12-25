//! A pack's programs translated before the loader asks for them, several at a time.
//!
//! Translating a program takes nothing but its stage files, the options and how it draws, and
//! leaves nothing behind; what depends on the order (the notes, the buffer settings a later file
//! changes, which program of a fallback chain draws) is the loader's. So the loader runs twice
//! ([`Loader::ahead_of`]): first it only writes down what it would translate, taking every program
//! that is there and on for one that translates; those are translated on a few threads; then it
//! runs as it always did and finds them done. A program the first run did not foresee (the next of
//! a chain, where one failed) is translated there and then, so the plan can cost time but never
//! change what loads.
//!
//! The same stage file is read once, and a program two draws share is translated once.

use std::collections::HashMap;
use std::sync::Arc;
use std::sync::atomic::{AtomicUsize, Ordering};

use super::{Group, Loader, PostProgram, blank, contained, diagnostics, stage_text};
use crate::translate::translate_compute_with;
use crate::{ComputeProgram, GbuffersInputs, Preprocessed, Program, Target};
use naga::front::glsl::InterfaceLimits;

/// The most threads a pack is translated on, the loader's included: a phone's big cores, of which
/// the game draws on one meanwhile.
const MOST_THREADS: usize = 4;

/// naga's GLSL front end recurses into a pack's longest expressions: as much stack as the thread
/// the renderer loads a pack on.
const STACK_BYTES: usize = 16 << 20;

/// How a program is translated.
#[derive(Clone, Debug, PartialEq)]
pub(super) enum How {
    Composite(Target),
    Gbuffers(Box<GbuffersInputs>),
    Shadow(Box<GbuffersInputs>),
}

impl How {
    pub fn gbuffers(inputs: GbuffersInputs) -> Self {
        Self::Gbuffers(Box::new(inputs))
    }

    pub fn shadow(inputs: GbuffersInputs) -> Self {
        Self::Shadow(Box::new(inputs))
    }

    pub fn translate(
        &self,
        vertex: &Preprocessed,
        fragment: &Preprocessed,
        limits: InterfaceLimits,
    ) -> Translated<Program> {
        match self {
            Self::Composite(target) => {
                crate::translate_composite(vertex, fragment, *target, limits)
            }
            Self::Gbuffers(inputs) => {
                crate::translate_gbuffers(vertex, fragment, Target::Buffers, inputs, limits)
            }
            Self::Shadow(inputs) => crate::translate_shadow(vertex, fragment, inputs, limits),
        }
    }
}

type Translated<P> = Result<P, Vec<crate::Error>>;

/// A drawn program to translate.
#[derive(PartialEq)]
struct Drawn {
    vsh: String,
    fsh: String,
    how: How,
}

/// A compute stage to translate: its program's name (`composite_a`) and file.
#[derive(PartialEq)]
struct Compute {
    name: String,
    path: String,
}

/// Something to translate, how many times the loader asks for it, and what came of it (`None`
/// before it is translated, where its files are refused, and once the last asker took it).
struct Job<W, P> {
    what: W,
    asked: usize,
    done: Option<Translated<P>>,
}

fn add<W: PartialEq, P>(jobs: &mut Vec<Job<W, P>>, what: W) {
    match jobs.iter_mut().find(|j| j.what == what) {
        Some(job) => job.asked += 1,
        None => jobs.push(Job {
            what,
            asked: 1,
            done: None,
        }),
    }
}

fn take<W, P: Clone>(jobs: &mut [Job<W, P>], is: impl Fn(&W) -> bool) -> Option<Translated<P>> {
    let job = jobs.iter_mut().find(|j| is(&j.what))?;
    job.asked = job.asked.saturating_sub(1);
    if job.asked == 0 {
        job.done.take()
    } else {
        job.done.clone()
    }
}

#[derive(Default)]
pub(super) struct Jobs {
    drawn: Vec<Job<Drawn, Program>>,
    compute: Vec<Job<Compute, ComputeProgram>>,
    /// The stage files the jobs read, preprocessed.
    stages: HashMap<String, Arc<Preprocessed>>,
}

/// What a loader has of the programs it is about to load.
pub(super) enum Ahead {
    /// Nothing: each is translated as it loads.
    Off,
    /// The first run: they are written down instead of translated.
    Plan(Jobs),
    /// The second run: they are taken from here.
    Done(Jobs),
}

impl Ahead {
    pub fn plans(&self) -> bool {
        matches!(self, Self::Plan(_))
    }

    pub fn plan(&mut self, vsh: String, fsh: String, how: How) {
        if let Self::Plan(jobs) = self {
            add(&mut jobs.drawn, Drawn { vsh, fsh, how });
        }
    }

    pub fn plan_compute(&mut self, name: String, path: String) {
        if let Self::Plan(jobs) = self {
            add(&mut jobs.compute, Compute { name, path });
        }
    }

    pub fn take(&mut self, vsh: &str, fsh: &str, how: &How) -> Option<Translated<Program>> {
        let Self::Done(jobs) = self else { return None };
        take(&mut jobs.drawn, |d| {
            d.vsh == vsh && d.fsh == fsh && d.how == *how
        })
    }

    pub fn take_compute(&mut self, path: &str) -> Option<Translated<ComputeProgram>> {
        let Self::Done(jobs) = self else { return None };
        take(&mut jobs.compute, |c| c.path == path)
    }
}

/// What the first run takes a program for: one that translates and changes nothing.
pub(super) fn planned(name: String, group: Group) -> PostProgram {
    PostProgram {
        name,
        group,
        program: None,
        buffers: Vec::new(),
        buffer_blends: Vec::new(),
        blend: None,
        vanilla_sky_blends: false,
        flips: Vec::new(),
        mipmaps: 0,
        compute: Vec::new(),
        geometry_triangles: 0,
        scale: super::FULL,
    }
}

impl Loader<'_> {
    /// Runs `load`, which loads programs with this loader, with the ones it will load translated
    /// before.
    pub(super) fn ahead_of(&mut self, load: impl Fn(&mut Loader<'_>)) {
        #[cfg(test)]
        if !super::tests::AHEAD.get() {
            return load(self);
        }
        let mut scratch = blank(self.folder, self.properties, None);
        let mut planner = Loader {
            pack: self.pack,
            folder: self.folder,
            properties: self.properties,
            macros: self.macros,
            switches: self.switches.clone(),
            options: self.options.clone(),
            geometry: self.geometry.clone(),
            limits: self.limits,
            indirect: self.indirect.clone(),
            ahead: Ahead::Plan(Jobs::default()),
            post: &mut scratch,
        };
        load(&mut planner);
        if let Ahead::Plan(jobs) = planner.ahead {
            self.ahead = Ahead::Done(self.translate_ahead(jobs));
        }
        load(self);
        self.ahead = Ahead::Off;
    }

    fn translate_ahead(&self, mut jobs: Jobs) -> Jobs {
        let mut paths: Vec<&String> = (jobs.drawn.iter())
            .flat_map(|j| [&j.what.vsh, &j.what.fsh])
            .chain(jobs.compute.iter().map(|j| &j.what.path))
            .collect();
        paths.sort_unstable();
        paths.dedup();
        // A set of macros counts the work its expansions do, so each thread has its own.
        let (pack, images) = (self.pack, &self.post.images[..]);
        let read = each(
            &paths,
            || self.macros.clone(),
            |macros, path| Arc::new(stage_text(pack, path, macros, images)),
        );
        let stages: HashMap<String, Arc<Preprocessed>> =
            paths.into_iter().cloned().zip(read).collect();
        // The loader refuses a program with a file it could not read before it asks for this.
        let whole = |path: &String| {
            let stage = stages.get(path)?;
            diagnostics(stage).is_empty().then_some(&**stage)
        };
        enum Done {
            Drawn(Option<Translated<Program>>),
            Compute(Option<Translated<ComputeProgram>>),
        }
        let options = self.options.clone();
        let indirect: Vec<_> = (jobs.compute.iter())
            .map(|j| self.indirect_of(&j.what.name, &options).ok())
            .collect();
        let (count, limits) = (jobs.drawn.len(), self.limits);
        let all: Vec<usize> = (0..count + jobs.compute.len()).collect();
        let done = each(
            &all,
            || (),
            |(), &i| match jobs.drawn.get(i) {
                Some(Job { what, .. }) => Done::Drawn((|| {
                    let (vertex, fragment) = (whole(&what.vsh)?, whole(&what.fsh)?);
                    Some(contained(&what.fsh, || {
                        what.how.translate(vertex, fragment, limits)
                    }))
                })()),
                None => Done::Compute((|| {
                    let what = &jobs.compute[i - count].what;
                    let stage = whole(&what.path)?;
                    let indirect = indirect[i - count]?;
                    Some(contained(&what.path, || {
                        translate_compute_with(stage, indirect)
                    }))
                })()),
            },
        );
        for (i, done) in done.into_iter().enumerate() {
            match done {
                Done::Drawn(program) => jobs.drawn[i].done = program,
                Done::Compute(program) => jobs.compute[i - count].done = program,
            }
        }
        jobs.stages = stages;
        jobs
    }

    /// [`Loader::preprocess`], from what was read ahead where it was.
    pub(super) fn stage(&self, path: &str) -> Arc<Preprocessed> {
        if let Ahead::Done(jobs) = &self.ahead
            && let Some(stage) = jobs.stages.get(path)
        {
            #[cfg(test)]
            super::tests::STAGES_READ.with_borrow_mut(|read| read.push(path.to_owned()));
            return stage.clone();
        }
        Arc::new(self.preprocess(path))
    }
}

/// `f` of every item, in their order, on this thread and as many more as help, each with what `own`
/// makes for it. A thread the system refuses is one less; a panic in one is this thread's.
fn each<T: Sync, R: Send, O: Send>(
    items: &[T],
    own: impl Fn() -> O,
    f: impl Fn(&O, &T) -> R + Sync,
) -> Vec<R> {
    let next = AtomicUsize::new(0);
    let work = |own: O| {
        let mut done = Vec::new();
        loop {
            let i = next.fetch_add(1, Ordering::Relaxed);
            let Some(item) = items.get(i) else {
                return done;
            };
            done.push((i, f(&own, item)));
        }
    };
    let cores = std::thread::available_parallelism().map_or(1, std::num::NonZero::get);
    let mut done = std::thread::scope(|scope| {
        let helpers: Vec<_> = (1..cores.min(MOST_THREADS).min(items.len()))
            .map_while(|_| {
                let (work, own) = (&work, own());
                std::thread::Builder::new()
                    .name("Shader pack".into())
                    .stack_size(STACK_BYTES)
                    .spawn_scoped(scope, move || work(own))
                    .ok()
            })
            .collect();
        let mut done = work(own());
        for helper in helpers {
            match helper.join() {
                Ok(more) => done.extend(more),
                Err(panic) => std::panic::resume_unwind(panic),
            }
        }
        done
    });
    done.sort_unstable_by_key(|(i, _)| *i);
    done.into_iter().map(|(_, r)| r).collect()
}

#[cfg(test)]
mod tests {
    use crate::post::tests::AHEAD;
    use crate::{GameInputs, GbuffersInputs, Macros, Pack, Post, Values, load_post};

    fn terrain() -> GameInputs {
        let inputs = GbuffersInputs {
            declarations: "layout(location = 0) in vec3 hz_v_pos;".into(),
            body: "    hz_Vertex = vec4(hz_v_pos, 1.0);\n    hz_Color = vec4(1.0);\n".into(),
            ..Default::default()
        };
        GameInputs {
            terrain: Some(inputs.clone()),
            entities: Some(inputs.clone()),
            hand: Some(inputs),
            ..Default::default()
        }
    }

    fn load(pack: &Pack, ahead: bool) -> Post {
        let mut macros = Macros::standard();
        let (properties, _) = crate::read_properties(pack, &mut macros);
        AHEAD.set(ahead);
        let post = load_post(pack, "", &properties, &macros, &terrain());
        AHEAD.set(true);
        post
    }

    /// What loads and in what order, with the modules: all a renderer builds from.
    fn seen(post: &Post) -> Vec<String> {
        let program = |p: &crate::PostProgram| {
            let modules = (p.program.as_ref())
                .map(|q| format!("{:?} {:?} {:?}", q.vertex, q.fragment, q.interface));
            let compute: Vec<String> = (p.compute.iter())
                .map(|(n, c)| format!("{n} {:?}", c.module))
                .collect();
            format!("{} {:?} {modules:?} {compute:?}", p.name, p.buffers)
        };
        let drawn = [
            &post.terrain,
            &post.water,
            &post.entities,
            &post.hand,
            &post.shadow,
            &post.shadow_entities,
        ];
        (post.programs.iter())
            .chain(drawn.into_iter().flatten())
            .map(program)
            .chain(post.notes.clone())
            .chain([format!("{:?} {:?}", post.config, post.skipped)])
            .collect()
    }

    /// Translated ahead or as it loads, a pack is the same: programs that share a stage, one that
    /// fails and falls back to the next of its chain, a compute stage, a shadow pass and settings
    /// two files disagree on, each note in its place.
    #[test]
    fn a_pack_translated_ahead_is_the_one_translated_as_it_loads() {
        let vsh = "#version 120\nvarying vec2 uv;\nvoid main() { uv = gl_MultiTexCoord0.xy; gl_Position = ftransform(); }\n";
        let fsh = |body: &str| {
            format!(
                "#version 120\nvarying vec2 uv;\nuniform sampler2D colortex0;\nuniform sampler2D shadowtex0;\n{body}"
            )
        };
        let plain = fsh(
            "/*\nconst int colortex0Format = RGBA16F;\n*/\nvoid main() { gl_FragData[0] = texture2D(colortex0, uv) + texture2D(shadowtex0, uv); }\n",
        );
        let other = fsh(
            "/*\nconst int colortex0Format = RGBA8;\n*/\nvoid main() { gl_FragData[0] = texture2D(colortex0, uv); }\n",
        );
        let broken = fsh("void main() { gl_FragData[0] = nothing_here; }\n");
        let files = [
            ("shaders/composite.vsh", vsh),
            ("shaders/composite.fsh", &*plain),
            ("shaders/composite1.vsh", vsh),
            ("shaders/composite1.fsh", &*other),
            (
                "shaders/composite1.csh",
                "#version 430\nlayout(local_size_x = 8) in;\nconst ivec3 workGroups = ivec3(1, 1, 1);\nlayout(rgba16f) writeonly uniform image2D colorimg1;\nvoid main() { imageStore(colorimg1, ivec2(0), vec4(1.0)); }\n",
            ),
            ("shaders/composite2.vsh", vsh),
            ("shaders/composite2.fsh", &*broken),
            ("shaders/gbuffers_terrain.vsh", vsh),
            ("shaders/gbuffers_terrain.fsh", &*broken),
            ("shaders/gbuffers_textured.vsh", vsh),
            ("shaders/gbuffers_textured.fsh", &*other),
            ("shaders/shadow.vsh", vsh),
            ("shaders/shadow.fsh", &*other),
        ];
        let pack = Pack::from_zip_bytes("p.zip", crate::pack::tests::zip(&files)).unwrap();
        let (ahead, plain) = (load(&pack, true), load(&pack, false));
        assert_eq!(seen(&ahead), seen(&plain));
        let names: Vec<&str> = ahead.programs.iter().map(|p| p.name.as_str()).collect();
        assert_eq!(names, ["composite", "composite1"]);
        assert_eq!(ahead.programs[1].compute.len(), 1);
        assert_eq!(ahead.terrain.unwrap().name, "gbuffers_textured");
        assert!(ahead.shadow_pass && ahead.shadow.is_some());
    }

    /// A profile's switch turns on both what the stage files test and what `shaders.properties`
    /// tests: the program it enables and the image that program stores into without a format.
    #[test]
    fn a_profiles_switch_reaches_the_properties_too() {
        let files = [
            (
                "shaders/shaders.properties",
                "profile.HIGH=GLOW\nprogram.composite.enabled=GLOW\n#ifdef GLOW\n\
                 image.glowImage = none red_integer r32ui unsigned_int false false 4 4\n#endif\n",
            ),
            (
                "shaders/composite.csh",
                "#version 430\n//#define GLOW\nlayout(local_size_x = 1) in;\n\
                 const ivec3 workGroups = ivec3(1, 1, 1);\n#ifdef GLOW\n\
                 writeonly uniform uimage2D glowImage;\n#endif\n\
                 void main() {\n#ifdef GLOW\nimageStore(glowImage, ivec2(0), uvec4(1u));\n#endif\n}\n",
            ),
        ];
        let mut pack = Pack::from_zip_bytes("p.zip", crate::pack::tests::zip(&files)).unwrap();
        assert!(load(&pack, true).programs.is_empty());
        let (properties, _) = crate::read_properties(&pack, &mut Macros::standard());
        pack.set_values(Values::profile(&properties, "HIGH").unwrap());
        let post = load(&pack, true);
        assert_eq!(post.skipped, []);
        assert_eq!(post.programs.len(), 1);
        assert_eq!(post.images.len(), 1);
    }
}
