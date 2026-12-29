"""Fullscreen album-art stages using the same responsive liquid Line."""
import math
import time

from PyQt5.QtCore import Qt, QRectF
from PyQt5.QtGui import (QColor, QFont, QImage, QLinearGradient, QPainter,
                        QPainterPath, QPen, QPixmap, QRadialGradient)
from PyQt5.QtWidgets import QPushButton, QWidget

from line import LineMotion, draw_line


def clamp(value):
    return max(0.0,min(1.0,value))


def soft(color,scale,base=6):
    return QColor(base+int(color.red()*scale),base+int(color.green()*scale),
                  base+int(color.blue()*scale))


def backdrop_tone(color):
    hue,saturation,value,_=color.getHsvF()
    if saturation<.18:
        level=round(255*max(.21,min(.37,.19+value*.22)))
        return QColor(level,level,level)
    return QColor.fromHsvF(hue,max(.42,min(.93,saturation*.95+.04)),
                           max(.32,min(.60,.25+value*.34)))


def mix(first,second,amount):
    return QColor(round(first.red()*(1-amount)+second.red()*amount),
                  round(first.green()*(1-amount)+second.green()*amount),
                  round(first.blue()*(1-amount)+second.blue()*amount))


def stamp(milliseconds):
    seconds=max(0,int(milliseconds)//1000)
    return f'{seconds//60}:{seconds%60:02d}'


class LineStageWindow(QWidget):
    def __init__(self,app,mode):
        super().__init__()
        self.app=app
        self.mode=mode
        edge=next((overlay for overlay in app.overlays if overlay.kind=='edge'),None)
        self.motion=edge.line_motion if edge else LineMotion()
        self.color_live=None
        self.background_image=None
        self.background_key=None
        self.cover_image=None
        self.cover_key=None
        self.last_frame=time.monotonic()
        self.setWindowTitle('Lit · '+('Black Stage' if mode=='Black' else 'Colour Stage'))
        self.setStyleSheet('background:transparent;color:white')
        self.exit_button=QPushButton('Exit stage  ·  Esc / Ctrl',self)
        self.exit_button.setFixedSize(205,42)
        self.exit_button.setStyleSheet('background:#171a20;color:#edf0f5;border:1px solid #626772;border-radius:10px;padding:9px 12px')
        self.exit_button.clicked.connect(app.exit_line_stage)

    def resizeEvent(self,event):
        self.exit_button.move(self.width()-230,24)
        super().resizeEvent(event)

    def keyPressEvent(self,event):
        if event.key() in (Qt.Key_Escape,Qt.Key_Control) or (
                event.key()==Qt.Key_G and event.modifiers()&Qt.ControlModifier):
            self.app.exit_line_stage()
            event.accept()
            return
        super().keyPressEvent(event)

    def closeEvent(self,event):
        if self.app.line_stage_active and not self.app.stopping:
            self.app.quit_app()
        event.accept()

    def palette(self):
        swatches=self.app.media_state.get('palette')
        if swatches:
            return QColor(swatches[0]),QColor(swatches[1])
        accent=QColor(self.app.media_state.get('line_color') or self.app.settings['line_color'])
        return accent,QColor(accent).darker(155)

    def paint_background(self,p,width,height,first,second):
        if self.mode=='Black':
            p.fillRect(self.rect(),Qt.black)
            return
        key=(width,height,first.rgb(),second.rgb())
        if key!=self.background_key:
            image=QImage(width,height,QImage.Format_RGB32)
            background=QPainter(image)
            primary=backdrop_tone(first)
            secondary=backdrop_tone(second)
            gradient=QLinearGradient(0,0,width,height)
            gradient.setColorAt(0,primary)
            gradient.setColorAt(.58,mix(primary,secondary,.24))
            gradient.setColorAt(1,mix(primary,secondary,.12).darker(116))
            background.fillRect(image.rect(),gradient)
            bloom=QRadialGradient(width*.62,height*.42,min(width,height)*1.15)
            tint=QColor(secondary); tint.setAlpha(32)
            bloom.setColorAt(0,tint)
            tint.setAlpha(0); bloom.setColorAt(1,tint)
            background.fillRect(image.rect(),bloom)
            background.end()
            self.background_image=image
            self.background_key=key
        p.drawImage(0,0,self.background_image)

    def paintEvent(self,event):
        p=QPainter(self)
        p.setRenderHint(QPainter.Antialiasing)
        p.setRenderHint(QPainter.SmoothPixmapTransform)
        width,height=self.width(),self.height()
        first,second=self.palette()
        self.paint_background(p,width,height,first,second)

        settings=self.app.settings
        rms,bands,beat=self.app.analyser.motion()
        now=time.monotonic()
        dt=max(0,min(.1,now-self.last_frame))
        self.last_frame=now
        if settings['line_audio_reactivity']:
            scale=settings['line_audio_sensitivity']/100
            energy=min(1,rms*scale*10)
            beat=min(1,beat*scale)
            build=self.app.dynamics.build
            impact=max(self.app.dynamics.impact,self.app.dynamics.drop*.8)
        else:
            energy=beat=build=impact=0
        playing=(self.app.media_state['playing'] if self.app.media_state['title'] else rms>.003)
        phase,pulse,split=self.motion.advance(dt,beat,energy,build,impact,
                                              playing,settings['line_speed'])
        target=QColor(self.app.media_state.get('line_color') or settings['line_color'])
        if self.color_live is None: self.color_live=QColor(target)
        self.color_live=QColor(round(self.color_live.red()*.9+target.red()*.1),
                               round(self.color_live.green()*.9+target.green()*.1),
                               round(self.color_live.blue()*.9+target.blue()*.1))
        draw_line(p,width,height,phase,settings,self.color_live,pulse,energy,build,
                  split,self.motion.length)
        self.draw_center(p,width,height,first,second)
        p.end()

    def draw_center(self,p,width,height,first,second):
        cx=width*.5
        art_fraction=.40 if height<650 else .55
        art_size=round(max(150,min(width*.39,height*art_fraction,600)))
        tracker_width=min(width*.52,art_size+170)
        top=(height-art_size)*.5-20
        art=QRectF(cx-art_size*.5,top,art_size,art_size)
        for offset,shade,alpha in ((21,second,30),(12,first,53),(5,second,80)):
            layer=QColor(shade); layer.setAlpha(alpha)
            p.setPen(Qt.NoPen); p.setBrush(layer)
            p.drawRoundedRect(art.translated(offset,offset),16,16)
        border=QColor(first); border.setAlpha(115)
        p.setPen(QPen(border,1.5)); p.setBrush(QColor(9,10,14,255))
        p.drawRoundedRect(art,13,13)
        pixmap=self.app.artwork_pixmap
        if pixmap and not pixmap.isNull():
            key=(pixmap.cacheKey(),art_size)
            if key!=self.cover_key:
                side=min(pixmap.width(),pixmap.height())
                source=QRectF((pixmap.width()-side)*.5,(pixmap.height()-side)*.5,side,side)
                size=art_size-4
                cover=QPixmap(size,size)
                cover.fill(Qt.transparent)
                painter=QPainter(cover)
                painter.setRenderHint(QPainter.Antialiasing)
                painter.setRenderHint(QPainter.SmoothPixmapTransform)
                clip=QPainterPath(); clip.addRoundedRect(QRectF(0,0,size,size),11,11)
                painter.setClipPath(clip)
                painter.drawPixmap(QRectF(0,0,size,size),pixmap,source)
                painter.end()
                self.cover_image=cover
                self.cover_key=key
            p.drawPixmap(round(art.left()+2),round(art.top()+2),self.cover_image)
        else:
            gradient=QLinearGradient(art.topLeft(),art.bottomRight())
            gradient.setColorAt(0,soft(first,.7,15))
            gradient.setColorAt(1,soft(second,.5,12))
            p.setPen(Qt.NoPen); p.setBrush(gradient)
            p.drawRoundedRect(art.adjusted(3,3,-3,-3),11,11)
            p.setPen(QColor(255,255,255,150))
            p.setFont(QFont('Segoe UI',max(16,int(art_size*.055)),QFont.DemiBold))
            p.drawText(art,Qt.AlignCenter,'AURASYNC')

        title=self.app.media_state['title'] or 'System audio'
        artist=self.app.media_state['artist'] or 'Lit'
        text_x=max(36,width*.035)
        text_width=min(width*.80,1100)
        title_font=QFont('Segoe UI')
        title_font.setPixelSize(max(25,min(34,round(height*.033))))
        title_font.setWeight(QFont.Bold)
        title_font.setLetterSpacing(QFont.AbsoluteSpacing,.15)
        p.setFont(title_font)
        title=p.fontMetrics().elidedText(title,Qt.ElideRight,int(text_width))
        p.setPen(QColor(248,249,251))
        p.drawText(QRectF(text_x,height-119,text_width,44),Qt.AlignLeft|Qt.AlignVCenter,title)
        artist_font=QFont('Segoe UI')
        artist_font.setPixelSize(max(16,min(21,round(height*.020))))
        artist_font.setWeight(QFont.Medium)
        artist_font.setLetterSpacing(QFont.AbsoluteSpacing,.35)
        p.setFont(artist_font)
        artist=p.fontMetrics().elidedText(artist,Qt.ElideRight,int(text_width))
        p.setPen(QColor(225,227,231))
        p.drawText(QRectF(text_x,height-78,text_width,28),Qt.AlignLeft|Qt.AlignVCenter,artist)

        x=cx-tracker_width*.5
        track=QRectF(x,art.bottom()+28,tracker_width,5)
        base=QColor(240,242,245,86)
        p.setPen(Qt.NoPen); p.setBrush(base); p.drawRoundedRect(track,2.5,2.5)
        duration=self.app.media_state.get('duration')
        position=self.app.position_ms() if self.app.media_state.get('position') is not None else None
        if duration and position is not None:
            fraction=clamp(position/duration)
            p.setBrush(self.color_live)
            p.drawRoundedRect(QRectF(track.left(),track.top(),max(2,track.width()*fraction),5),2.5,2.5)
        timer_font=QFont('Segoe UI')
        timer_font.setPixelSize(14)
        p.setFont(timer_font)
        p.setPen(QColor(225,227,231))
        p.drawText(QRectF(x,track.bottom()+8,90,22),Qt.AlignLeft,
                   stamp(position) if position is not None else '—:——')
        p.drawText(QRectF(x+tracker_width-90,track.bottom()+8,90,22),Qt.AlignRight,
                   stamp(duration) if duration else '—:——')
