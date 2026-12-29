"""A single perimeter stroke with short music-driven branches."""
import math

from PyQt5.QtCore import Qt, QPointF
from PyQt5.QtGui import QColor, QPainterPath, QPen

from ambient import rounded_point


def clamp(value):
    return max(0.0,min(1.0,value))


class LineMotion:
    def __init__(self):
        self.phase=0.0
        self.velocity=0.0
        self.length=1.0
        self.pulse=0.0
        self.split=0.0
        self.last_beat=0.0
        self.last_impact=0.0
        self.brake_remaining=0.0

    def advance(self,dt,beat,energy,build,impact,playing,speed=100):
        dt=max(0.0,min(.1,dt))
        beat=clamp(beat); energy=clamp(energy); build=clamp(build); impact=clamp(impact)
        if playing and beat>.73 and self.last_beat<=.73:
            self.pulse=max(self.pulse,beat)
            self.split=max(self.split,.55*beat)
        if playing and impact>.67 and self.last_impact<=.67:
            self.pulse=max(self.pulse,impact)
            self.split=max(self.split,.9*impact)
            self.brake_remaining=.9
        self.last_beat=beat
        self.last_impact=impact
        self.pulse*=math.exp(-dt/.38)
        self.split*=math.exp(-dt/.48)
        self.brake_remaining=max(0,self.brake_remaining-dt)
        pace=(.009 if not playing else .065+energy*.17+build*.16+
              self.pulse*.20+impact*.22)
        target_velocity=pace*(.35 if self.brake_remaining else 1)
        self.velocity+=(target_velocity-self.velocity)*(1-math.exp(-dt/.13))
        target_length=(.58+energy*.55+build*.43+self.pulse*.50) if playing else .55
        self.length+=(target_length-self.length)*(1-math.exp(-dt/.17))
        self.phase=(self.phase+dt*self.velocity*max(.2,speed/100))%1
        return self.phase,self.pulse,self.split


def _point(width,height,t,margin,inset=0):
    x,y=rounded_point(width,height,t,margin=margin,radius=28)
    dx=width*.5-x; dy=height*.5-y
    length=max(1,math.hypot(dx,dy))
    return QPointF(x+dx/length*inset,y+dy/length*inset)


def _smooth_path(points):
    path=QPainterPath(points[0])
    for index in range(1,len(points)-1):
        midpoint=(points[index]+points[index+1])*.5
        path.quadTo(points[index],midpoint)
    path.lineTo(points[-1])
    return path


def _ribbon_path(outer,inner):
    path=_smooth_path(outer)
    reverse=list(reversed(inner))
    for index in range(1,len(reverse)-1):
        path.quadTo(reverse[index],(reverse[index]+reverse[index+1])*.5)
    path.lineTo(reverse[-1])
    path.closeSubpath()
    return path


def snake_span(settings,length_factor):
    """Keep the body long enough to cross at least two adjacent corners."""
    extra=(float(settings['line_span'])-18)*.002+(float(length_factor)-.65)*.22
    return max(.535,min(.79,.535+extra))


def draw_line(p,width,height,phase,settings,color,pulse,energy,build=0.0,split=0.0,
              length_factor=1.0):
    """Paint one tapered liquid body with a brief branch that rejoins it."""
    if width<20 or height<20: return
    pulse=clamp(pulse); energy=clamp(energy); build=clamp(build); split=clamp(split)
    base_direction=1 if settings['line_direction']=='Clockwise' else -1
    direction=base_direction
    head=base_direction*phase
    span=snake_span(settings,length_factor)
    thickness=max(1.0,float(settings['line_thickness']))
    margin=.8
    intensity=clamp(settings['line_intensity']/100)
    glow=max(0.0,float(settings['line_glow']))*.28
    outer=[]; body=[]; middle=[]; halo=[]
    count=144
    for index in range(count+1):
        u=index/count
        t=head-direction*span+direction*span*u
        taper=math.sin(math.pi*u)**.68
        wave=math.sin(u*math.tau*1.65-phase*math.tau*1.9)
        crest=math.exp(-((u-(.28+.44*(.5+.5*math.sin(phase*math.tau*1.3))))/.15)**2)
        depth=(8+thickness*1.2+energy*15+build*16+pulse*24)
        depth*=taper*(.48+.52*wave**2)*(.74+.26*u)*(1+pulse*.65*crest)
        outer.append(_point(width,height,t,margin))
        body.append(_point(width,height,t,margin,depth))
        middle.append(_point(width,height,t,margin,depth*.47))
        halo.append(_point(width,height,t,margin,depth+glow*taper))

    p.setPen(Qt.NoPen)
    shade=QColor(color); shade.setAlpha(round((24+energy*10+pulse*15)*intensity))
    p.setBrush(shade); p.drawPath(_ribbon_path(outer,halo))
    shade.setAlpha(round((160+energy*22+pulse*30)*intensity))
    p.setBrush(shade); p.drawPath(_ribbon_path(outer,body))
    shade.setAlpha(round((62+energy*16+pulse*20)*intensity))
    p.setBrush(shade); p.drawPath(_ribbon_path(outer,middle))
    p.setBrush(Qt.NoBrush)

    if split>.08:
        start=.57; stop=.83
        branch_points=[]
        for index in range(33):
            u=start+(stop-start)*index/32
            envelope=math.sin(math.pi*(u-start)/(stop-start))**1.4
            base=body[round(u*count)]
            edge=outer[round(u*count)]
            dx=width*.5-edge.x(); dy=height*.5-edge.y()
            length=max(1,math.hypot(dx,dy))
            distance=(4+thickness*2)*split*envelope
            branch_points.append(QPointF(base.x()+dx/length*distance,
                                         base.y()+dy/length*distance))
        branch=_smooth_path(branch_points)
        shade=QColor(color); shade.setAlpha(round(165*split*intensity))
        p.setPen(QPen(shade,max(1,thickness*.48),Qt.SolidLine,Qt.RoundCap,Qt.RoundJoin))
        p.drawPath(branch)
