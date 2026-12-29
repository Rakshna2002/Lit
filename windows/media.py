import asyncio
import sys
from pathlib import Path
from PyQt5.QtCore import QThread, pyqtSignal
from palette import extract_palette, extract_line_color

sys.path.insert(0, str(Path(__file__).resolve().parent / 'vendor'))

class MediaWorker(QThread):
    changed = pyqtSignal(dict)

    def __init__(self):
        super().__init__()
        self.running = True
        self.error = None

    def stop(self):
        self.running = False
        self.wait(2000)

    def run(self):
        try: asyncio.run(self.observe())
        except Exception as e: self.error = str(e)

    async def artwork_palette(self, properties):
        if not properties or not properties.thumbnail: return None
        from winrt.windows.storage.streams import DataReader
        stream=await properties.thumbnail.open_read_async()
        try:
            size=min(int(stream.size),8*1024*1024)
            if size<=0: return None
            with DataReader(stream) as reader:
                count=await reader.load_async(size)
                data=bytearray(count)
                reader.read_bytes(data)
            return extract_palette(data),bytes(data),extract_line_color(data)
        finally:
            stream.close()

    async def observe(self):
        from winrt.windows.media.control import GlobalSystemMediaTransportControlsSessionManager as Manager
        manager = await Manager.request_async()
        last_key = None
        properties = None
        last_track = None
        palette = None
        artwork = None
        line_color = None
        while self.running:
            try:
                session = manager.get_current_session()
                if session is None:
                    self.changed.emit({'title':'','artist':'','album':'','playing':False,'position':None,'duration':None,'palette':None,'artwork':None,'line_color':None})
                    last_key = None
                    last_track = None
                    palette = None
                    artwork = None
                    line_color = None
                else:
                    key = session.source_app_user_model_id
                    if key != last_key or properties is None:
                        properties = await session.try_get_media_properties_async()
                        last_key = key
                    else:
                        # Some players change tracks without changing their media session.
                        properties = await session.try_get_media_properties_async()
                    track=(properties.title,properties.artist) if properties else None
                    if track!=last_track or (artwork is None and properties and properties.thumbnail):
                        last_track=track
                        try:
                            result=await self.artwork_palette(properties)
                            palette,artwork,line_color=result if result else (None,None,None)
                        except Exception: palette,artwork,line_color=None,None,None
                    info = session.get_playback_info()
                    timeline = session.get_timeline_properties()
                    state = {'title': properties.title if properties else '',
                             'artist': properties.artist if properties else '',
                             'album': properties.album_title if properties else '',
                             'playing': int(info.playback_status) == 4,
                             'position': int(timeline.position.total_seconds()*1000) if timeline else None,
                             'duration': int(timeline.end_time.total_seconds()*1000) if timeline else None,
                             'palette':palette,'artwork':artwork,'line_color':line_color}
                    self.changed.emit(state)
            except Exception as e:
                self.error = str(e)
            await asyncio.sleep(.7)
