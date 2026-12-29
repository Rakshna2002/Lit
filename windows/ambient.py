import math

def circular_distance(a, b):
    return abs((a-b+.5)%1-.5)

def rounded_point(width,height,t,margin=2.5,radius=18):
    left=margin; top=margin; right=width-margin; bottom=height-margin
    radius=min(radius,(right-left)/4,(bottom-top)/4)
    horizontal=right-left-2*radius; vertical=bottom-top-2*radius
    arc=math.pi*radius/2; perimeter=2*(horizontal+vertical)+4*arc
    d=(t%1)*perimeter
    if d<horizontal:return left+radius+d,top
    d-=horizontal
    if d<arc:
        a=-math.pi/2+d/radius; return right-radius+radius*math.cos(a),top+radius+radius*math.sin(a)
    d-=arc
    if d<vertical:return right,top+radius+d
    d-=vertical
    if d<arc:
        a=d/radius; return right-radius+radius*math.cos(a),bottom-radius+radius*math.sin(a)
    d-=arc
    if d<horizontal:return right-radius-d,bottom
    d-=horizontal
    if d<arc:
        a=math.pi/2+d/radius; return left+radius+radius*math.cos(a),bottom-radius+radius*math.sin(a)
    d-=arc
    if d<vertical:return left,bottom-radius-d
    d-=vertical
    a=math.pi+d/radius; return left+radius+radius*math.cos(a),top+radius+radius*math.sin(a)

def crest_channels(position,phase,beat):
    split=.011+beat*.028
    bounce=1-abs(2*((phase*1.25)%1)-1)
    heads=((phase+split)%1,(phase-split)%1,(.76-phase*.83)%1,.12+.32*bounce)
    widths=(.046,.046,.07,.045)
    waves=[math.exp(-.5*(circular_distance(position,h)/w)**2) for h,w in zip(heads,widths)]
    return max(waves[0],waves[1],waves[3]*.9),waves[2]

def crest_strength(position, phase, beat, theme, bands):
    warm,cool=crest_channels(position,phase,beat)
    crest=max(warm,cool)
    if theme=='Spectrum':
        band=bands[min(5,int(position*6))]
        return min(1,crest*.78+band*.56)
    if theme=='Pulse': return min(1,crest*(.65+beat*.5)+beat*.25)
    return min(1,crest+beat*.15)
