import Java from 'frida-java-bridge';

const DIR = '/data/local/tmp/f515gtweaks/';
const MODE_ON = DIR + 'cover.on';
const HB = DIR + 'cover.hb';
const LOG = DIR + 'cover.log';

function append(path, s) {
  try {
    const f = new File(path, 'a');
    f.write(s + '\n');
    f.flush();
    f.close();
  } catch (e) {
  }
}

function log(s) {
  append(LOG, s);
}

function beat() {
  try {
    const f = new File(HB, 'r+');
    const v = '' + Date.now();
    const padded = v.length >= 13 ? v : ('0000000000000' + v).slice(-13);
    f.seek(0);
    f.write(padded);
    f.close();
  } catch (e) {
  }
}

function exists(path) {
  try {
    return Java.use('java.io.File').$new(path).exists();
  } catch (e) {
    return false;
  }
}

Java.perform(function () {
  log('cover agent start');
  let active = false;
  let touched = 0;
  let chooseErrCount = 0;

  function setRootsAlpha(value) {
    let n = 0;
    try {
      Java.choose('com.seres.media.listen.projection.card.F515ProjectionCard', {
        onMatch(card) {
          try {
            const b = card.binding.value;
            if (b) {
              const r = b.getRoot();
              if (r) {
                r.setAlpha(value);
                n++;
              }
            }
          } catch (e) {
          }
        },
        onComplete() {}
      });
    } catch (e) {
      if ((chooseErrCount++ % 30) === 0) {
        log('choose EXC ' + e);
      }
    }
    return n;
  }

  function setActive(next) {
    if (next === active) {
      return;
    }
    active = next;
    log('active=' + active);
    if (active) {
      touched = setRootsAlpha(0.0);
      log('hidden roots=' + touched);
    } else {
      const n = setRootsAlpha(1.0);
      touched = 0;
      log('restored roots=' + n);
    }
  }

  setActive(exists(MODE_ON));
  beat();
  let errTick = 0;
  setInterval(function () {
    try {
      beat();
      const on = exists(MODE_ON);
      if (on !== active) {
        setActive(on);
      } else {
        setRootsAlpha(active ? 0.0 : 1.0);
      }
      errTick = 0;
    } catch (e) {
      if (errTick++ % 20 === 0) {
        log('tick EXC ' + e);
      }
    }
  }, 700);
});
