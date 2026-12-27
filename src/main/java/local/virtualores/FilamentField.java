package local.virtualores;

/** Continuous, domain-warped cellular skeleton, plus seed-stable hard-core block sites. */
final class FilamentField {
    private static final double SCALE = 48;
    private final long seed;
    private final double[] phases = new double[7];
    FilamentField(long seed) {
        this.seed = seed;
        for (int i=1;i<phases.length;i++) phases[i]=unit(mix(seed+i))*Math.PI*2;
    }

    private static long mix(long v) {
        v = (v ^ (v >>> 30)) * 0xbf58476d1ce4e5b9L;
        v = (v ^ (v >>> 27)) * 0x94d049bb133111ebL;
        return v ^ (v >>> 31);
    }
    private long hash(int x, int y, int z, long salt) {
        return mix(seed ^ salt ^ x * 0x632be59bd9b4e019L
                ^ y * 0x9e3779b97f4a7c15L ^ z * 0x85157af5d66d27d5L);
    }
    private static double unit(long h) { return (h >>> 11) * 0x1.0p-53; }

    /** A common local maximum for ALL ores: no two sites touch, even diagonally across chunks. */
    boolean site(int x, int y, int z) {
        long h = hash(x,y,z,0x61c8864680b583ebL);
        if (unit(h) < .72) return false;
        for (int dx=-1;dx<=1;dx++) for (int dy=-1;dy<=1;dy++) for (int dz=-1;dz<=1;dz++) {
            if (dx==0 && dy==0 && dz==0) continue;
            long other=hash(x+dx,y+dy,z+dz,0x61c8864680b583ebL);
            // Equality is rejected at both sites rather than permitting a touching pair.
            if (Long.compareUnsigned(other,h)>=0) return false;
        }
        return true;
    }
    boolean accepts(OreKind ore, int x, int y, int z, double distance) {
        double phase=unit(mix(seed ^ ore.salt))*Math.PI*2;
        double variation=.5+.5*Math.sin((x+.5)*.023+phase)*Math.cos((y+.5)*.019+phase)*Math.sin((z+.5)*.021-phase);
        double width=ore.minRadius+(ore.maxRadius-ore.minRadius)*variation;
        return distance<=width && unit(hash(x,y,z,ore.salt ^ 0xd1b54a32d192ed03L))<ore.chance;
    }

    /** Distance proxy to Voronoi edges (three equidistant sites): threads join at four-site nodes. */
    double distance(int bx, int by, int bz) {
        double x=bx+.5,y=by+.5,z=bz+.5;
        // Smooth, bounded warping bends the skeleton without coordinate/chunk seams.
        x+=7*Math.sin(y*.031+phases[1])*Math.cos(z*.023+phases[2]);
        y+=7*Math.sin(z*.027+phases[3])*Math.cos((bx+.5)*.021+phases[4]);
        z+=7*Math.sin((bx+.5)*.029+phases[5])*Math.cos((by+.5)*.025+phases[6]);
        int gx=(int)Math.floor(x/SCALE),gy=(int)Math.floor(y/SCALE),gz=(int)Math.floor(z/SCALE);
        double first=Double.POSITIVE_INFINITY,second=first,third=first;
        // Sites stay within the central half of each cell; +/-2 includes the nearest three.
        for(int dx=-2;dx<=2;dx++)for(int dy=-2;dy<=2;dy++)for(int dz=-2;dz<=2;dz++) {
            int cx=gx+dx,cy=gy+dy,cz=gz+dz;
            long h=hash(cx,cy,cz,0x94d049bb133111ebL);
            double px=(cx+.25+.5*unit(h))*SCALE;
            double py=(cy+.25+.5*unit(mix(h+1)))*SCALE;
            double pz=(cz+.25+.5*unit(mix(h+2)))*SCALE;
            double d=(px-x)*(px-x)+(py-y)*(py-y)+(pz-z)*(pz-z);
            if(d<first){third=second;second=first;first=d;}
            else if(d<second){third=second;second=d;}
            else if(d<third)third=d;
        }
        return Math.sqrt(third)-Math.sqrt(first);
    }
}
