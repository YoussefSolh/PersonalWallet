"""What happens between the tap on the icon and the first frame of the app, from a trace of the benchmark."""
import sys
from perfetto.trace_processor import TraceProcessor

APP = "com.youssefsolh.personalwallet"
for path in sys.argv[1:]:
    tp = TraceProcessor(trace=path)
    q = lambda sql: list(tp.query(sql))
    tp.query("INCLUDE PERFETTO MODULE android.startup.startups;")
    starts = q(f"select startup_id, ts, dur, startup_type, package from android_startups where package = '{APP}'")
    if not starts:
        print("no start in", path); continue
    s = starts[0]
    t0, t1 = s.ts, s.ts + s.dur
    print(f"\n===== {path.split('/')[-1]}: {s.startup_type}, {s.dur / 1e6:.0f} ms")
    main = q(f"select utid, tid, process.start_ts as start_ts from thread join process using(upid) where process.name = '{APP}' and is_main_thread = 1 order by process.start_ts desc")
    main = [m for m in main if q(f"select 1 from thread_track join slice on slice.track_id = thread_track.id where utid = {m.utid} and slice.ts between {t0} and {t1} limit 1")][0]
    print(f"process began after {(main.start_ts - t0) / 1e6 if main.start_ts else 0:.0f} ms")
    print("-- main thread, by state")
    for r in q(f"select state, sum(min(ts+dur,{t1})-max(ts,{t0})) d from thread_state where utid={main.utid} and ts<{t1} and ts+dur>{t0} group by state order by d desc"):
        print(f"   {r.state:6} {r.d / 1e6:7.1f} ms")
    print("-- main thread, slices of 3 ms and more, with when they began")
    for r in q(f"""select slice.ts, slice.dur, slice.name, slice.depth from slice join thread_track on slice.track_id = thread_track.id
                  where utid = {main.utid} and slice.ts between {t0} and {t1} and slice.dur >= 3000000 order by slice.ts, depth"""):
        print(f"   {(r.ts - t0) / 1e6:7.1f} {r.dur / 1e6:7.1f} {'  ' * r.depth}{r.name[:150]}")
    print("-- other threads of the app, time on a processor")
    for r in q(f"""select thread.name, thread.tid, sum(min(ts+dur,{t1})-max(ts,{t0})) d from thread_state join thread using(utid) join process using(upid)
                  where process.name='{APP}' and state='Running' and ts<{t1} and ts+dur>{t0} group by utid order by d desc limit 16"""):
        print(f"   {r.d / 1e6:7.1f} ms {r.name} {r.tid}")
    print("-- the render thread, slices of 15 ms and more")
    for r in q(f"""select slice.ts, slice.dur, slice.name, slice.depth from slice join thread_track on slice.track_id = thread_track.id join thread using(utid) join process using(upid)
                  where process.name='{APP}' and thread.name='RenderThread' and slice.ts between {t0} and {t1} and slice.dur >= 15000000 order by slice.ts, depth"""):
        print(f"   {(r.ts - t0) / 1e6:7.1f} {r.dur / 1e6:7.1f} {'  ' * r.depth}{r.name[:110]}")
    print("-- the processors: how busy all of them were")
    for r in q(f"""select coalesce(process.name, thread.name) n, sum(min(ts+dur,{t1})-max(ts,{t0})) d from sched join thread using(utid) left join process using(upid)
                  where ts<{t1} and ts+dur>{t0} and utid!=0 group by n order by d desc limit 8"""):
        print(f"   {r.d / 1e6:7.1f} ms {r.n}")
    tp.close()
