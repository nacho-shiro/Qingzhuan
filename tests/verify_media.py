"""Independently decode only the synthetic samples collected by the QA instrumentation."""
import argparse
from array import array
from hashlib import sha256
from pathlib import Path
import json
import math
import re
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory
from zipfile import ZipFile

cli = argparse.ArgumentParser()
cli.add_argument("folder", type=Path)
cli.add_argument("--ffmpeg", default=shutil.which("ffmpeg") or ".tools/ffmpeg.exe")
cli.add_argument("--report", type=Path)
args = cli.parse_args()
root = args.folder
log = {}


def ffmpeg(path, *options):
    return subprocess.run([args.ffmpeg, "-hide_banner", "-nostdin", "-loglevel", "info", "-xerror",
                           "-i", str(path), *options], capture_output=True, check=True)


def decode(path, name=None):
    name = name or path.name
    if name in log:
        raise ValueError("Repeated sample name " + name)
    try:
        run = ffmpeg(path, "-map", "0:v?", "-map", "0:a?", "-f", "null", "-")
    except subprocess.CalledProcessError as error:
        print("Unable to decode", name, error.stderr.decode("utf8", "replace")[-800:])
        raise
    streams = run.stderr.decode("utf8", "replace").split("Stream mapping:")[0]
    assert "QZ_TEST_ONLY" not in streams, "Source metadata copied"
    audio = re.search(r"Audio: (\w+).*?, (\d+) Hz, ([^,]+)", streams)
    video = re.search(r"Video: (\w+).*?\b(\d{2,5})x(\d{2,5})\b", streams)
    assert audio or video, name
    log[name] = {"size": path.stat().st_size, "sha256": sha256(path.read_bytes()).hexdigest()}
    if audio:
        log[name].update(audio=audio[1], hz=int(audio[2]), layout=audio[3].strip())
    if video:
        log[name].update(video=video[1], width=int(video[2]), height=int(video[3]))


def pcm(path):
    raw = ffmpeg(path, "-vn", "-ac", "1", "-ar", "48000", "-c:a", "pcm_s16le", "-f", "s16le", "-").stdout
    values = array('h', raw)
    if sys.byteorder != 'little':
        values.byteswap()
    return values


def rms(samples):
    return math.sqrt(sum(x*x for x in samples) / len(samples))


def hevc_headers(path):
    trace = ffmpeg(path, "-map", "0:v:0", "-c:v", "copy", "-bsf:v", "trace_headers",
                   "-frames:v", "1", "-f", "null", "-").stderr.decode("utf8", "replace")
    assert re.search(r"diff_cu_qp_delta_depth\s+1 = 0", trace), path.name


def avi_timeline(path, name, fps, seconds, audio_rate):
    # Inspect the decoder's input timestamps. Frame counts alone miss empty
    # slots at the beginning, and constant-rate output could fill them in.
    trace = ffmpeg(path, "-an", "-vf", "showinfo", "-fps_mode", "passthrough",
                   "-f", "null", "-").stderr.decode("utf8", "replace")
    pts = [int(n) for n in re.findall(r"\bn:\s*\d+\s+pts:\s*(-?\d+)\s", trace)]
    assert re.search(rf"config in time_base:\s*1/{fps}\b", trace), name
    assert pts == list(range(fps*seconds)), (name, "AVI frame timestamps", pts[:8], len(pts), pts[-1:])
    info = log[name]
    assert info.get("hz") == audio_rate and info.get("audio") == ("mp3" if audio_rate else None), name
    if audio_rate:
        audio = pcm(path)
        assert abs(len(audio)/48000 - seconds) < .09, name
    info.update(frames=len(pts), fps=fps, first_pts=pts[0], last_pts=pts[-1])


def tone(samples, hz):
    # Estimate the peak using positive-going zero crossings away from fades.
    data = samples[24000:72000]
    result = sum(x <= 0 < y for x, y in zip(data, data[1:])) * 48000 / len(data)
    assert abs(result-hz) <= 3, (result, hz)
    return round(result, 1)


expected_audio = {
    "music.mp3": "mp3", "music-m4a.m4a": "aac", "music-aac.aac": "aac", "music-wav.wav": "pcm_s16le",
    "music-flac.flac": "flac", "music-aiff.aiff": "pcm_s16be", "music-alac.m4a": "alac", "music-ogg.ogg": "vorbis",
    "music-opus.opus": "opus", "music-wma.wma": "wmav2", "combined.wav": "pcm_s16le",
    "left.wav": "pcm_s16le", "right.wav": "pcm_s16le", "track2.wav": "pcm_s24le", "float.wav": "pcm_f32le",
    "lossless-alac.m4a": "alac", "lossless-aiff.aiff": "pcm_s24be", "lossless-flac.flac": "flac", "voice.mp3": "mp3"
}
expected_video = {
    "short.mp4": ("h264", "aac"), "short.mov": ("h264", "aac"), "short.mkv": ("h264", "aac"),
    "short.webm": ("vp9", "opus"), "short.avi": ("mpeg4", "mp3"), "short.gif": ("gif", None),
    "short.apng": ("apng", None), "hevc.mp4": ("hevc", "aac"), "vp8.webm": ("vp8", "opus"),
    "rotated.mp4": ("h264", None), "combined.mp4": ("h264", "aac"), "edited.mp4": ("h264", "aac"),
    "moving-hevc.mov": ("hevc", None), "moving-hevc.mkv": ("hevc", "aac"), "moving-hevc.mp4": ("hevc", None),
    "combined-hevc.mkv": ("hevc", "aac"),
    "trimmed.avi": ("mpeg4", "mp3"), "muted.avi": ("mpeg4", None), "combined.avi": ("mpeg4", "mp3")
}
avi_cases = {"short.avi": (12, 1, 48000), "trimmed.avi": (30, 2, 44100),
             "muted.avi": (30, 1, None), "combined.avi": (60, 2, 32000)}
for name, codec in expected_audio.items():
    decode(root/name)
    assert log[name].get('audio') == codec and 'video' not in log[name], (name, log[name])
for name, pair in expected_video.items():
    decode(root/name)
    assert (log[name].get("video"), log[name].get("audio")) == pair, (name, log[name])
    if name in avi_cases:
        avi_timeline(root/name, name, *avi_cases[name])
    if pair[0] == "hevc":
        hevc_headers(root/name)
        if name.startswith("moving-"):
            assert (log[name]["width"], log[name]["height"]) == (320, 184)
for name, dimensions in [("edited.mp4", (320, 180)), ("combined.mp4", (180, 320)), ("hevc.mp4", (160, 96)), ("rotated.mp4", (90, 160))]:
    assert (log[name]["width"], log[name]["height"]) == dimensions
for name in ["left.wav", "right.wav", "track2.wav"]:
    samples = pcm(root/name)
    freq = {"left.wav":440, "right.wav":880, "track2.wav":660}[name]
    log[name]["tone_hz"] = tone(samples, freq)
    if name != "track2.wav":
        assert abs(len(samples)-96000) < 200
        level = rms(samples[24000:72000])
        assert 2000 < level < 2600, level
        assert max(rms(samples[:2400]), rms(samples[-2400:])) < level * .2
        log[name]["steady_rms"] = round(level)
assert log["float.wav"]["hz"] == 96000 and log["voice.mp3"]["layout"] == 'mono'
for name in ("combined.mp4", "combined-hevc.mkv", "combined.avi"):
    joined = pcm(root/name)
    assert abs(len(joined)-96000) < 3500
    assert rms(joined[9000:38000]) > 1000 and rms(joined[58000:87000]) < 20
    log[name].update(first_rms=round(rms(joined[9000:38000])), second_rms=round(rms(joined[58000:87000])))
pixels = ffmpeg(root/'edited.mp4','-an','-pix_fmt','yuv420p','-fps_mode','passthrough','-f','rawvideo','-').stdout
stride = 320*180*3//2
frames = len(pixels)//stride
assert 19 <= frames <= 21 and len(pixels)%stride == 0
assert max(abs(v-128) for v in pixels[320*180:stride]) < 6
assert abs(len(pcm(root/'edited.mp4'))/48000-frames/20) < .09
log['edited.mp4']['frames'] = frames
for stem, ext in [('audio', 'flac'), ('video', 'mp4'), ('hevc', 'mp4'), ('avi', 'avi')]:
    with ZipFile(root/(stem+'.zip')) as z, TemporaryDirectory() as folder:
        prefix = 'audio' if stem == 'audio' else 'video'
        assert z.testzip() is None and z.namelist() == [f"{prefix}-{n:03d}.{ext}" for n in (1, 2)]
        for n in z.namelist():
            p=Path(folder)/n
            p.write_bytes(z.read(n))
            decode(p, stem+'.zip/'+n)
            if stem == 'audio':
                assert log[stem+'.zip/'+n]['audio']=='flac'
            elif stem == 'avi':
                name = 'avi.zip/'+n
                assert log[name]['video']=='mpeg4'
                avi_timeline(p, name, 15, 1, 44100 if n == 'video-001.avi' else None)
            elif stem == 'hevc':
                assert log[stem+'.zip/'+n]['video']=='hevc'
                hevc_headers(p)
            else:
                assert log[stem+'.zip/'+n]['video']=='h264'
if args.report:
    args.report.write_text(json.dumps(log,indent=2,ensure_ascii=False)+'\n',encoding='utf8')
print("PASS",len(log),"independent file decodes, AVI timestamps, ZIP order, 440/880/660 Hz, volume, fades, mute padding, 2x sync, grayscale and output geometry.")
