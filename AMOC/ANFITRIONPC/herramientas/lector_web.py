"""Solo páginas públicas. DNS validado y conexión a la IP ya aprobada, sin cookies."""
import http.client
import ipaddress
import re
import socket
import ssl
from html.parser import HTMLParser
from time import monotonic
from urllib.parse import urlsplit, urljoin, urlunsplit, quote, unquote

LIMITE=600_000


def publica(ip):
    addr=ipaddress.ip_address(ip)
    if getattr(addr,"ipv4_mapped",None):
        addr=addr.ipv4_mapped
    if addr.version==6 and (addr.sixtofour or addr.teredo or
                            addr in ipaddress.ip_network("64:ff9b::/96") or
                            addr in ipaddress.ip_network("64:ff9b:1::/48")):
        return False
    return addr.is_global and not (addr.is_multicast or addr.is_reserved or addr.is_loopback
                                    or addr.is_link_local or addr.is_unspecified or addr.is_private)


def valida(url):
    if not isinstance(url,str) or len(url)>1200 or re.search(r'[\x00-\x20\\\x7f]',url):
        raise ValueError("URL inválida.")
    try:
        u=urlsplit(url)
        host=(u.hostname or "").rstrip(".").encode("idna").decode("ascii").lower()
        puerto=u.port
    except (UnicodeError,ValueError):
        raise ValueError("Dirección inválida.") from None
    if (u.scheme not in ("http","https") or u.username is not None or
            puerto not in (None,443 if u.scheme=="https" else 80)
            or not host or len(host)>253 or "%" in host):
        raise ValueError("Solo se admiten enlaces web públicos en puertos estándar.")
    try:
        ip=ipaddress.ip_address(host)
    except ValueError:
        if (not re.fullmatch(r"[a-z0-9.-]+\.[a-z]{2,63}",host) or
                host.endswith((".local",".localhost",".internal",".lan",".home",".onion"))):
            raise ValueError("Dominio no público.")
    else:
        if not publica(str(ip)):
            raise ValueError("Dirección no pública.")
        if ip.version==6:
            host="["+host+"]"
    if re.search(r"(?:^|[?&;])(?:password|pass|access_token|token|auth|session|key|apikey|signature|sig|code)=",unquote(u.query),re.I):
        raise ValueError("Enlace con posibles credenciales.")
    return urlunsplit((u.scheme,host,quote(u.path or "/",safe="/:%@!$&'()*+,;=-._~"),
                       quote(u.query,safe="=&/:?%+@,;!$'()*-._~"),""))


def descargar(url,cancelar):
    fin=monotonic()+12
    for salto in range(4):
        if cancelar.is_set() or monotonic()>=fin:
            raise TimeoutError
        url=valida(url)
        u=urlsplit(url)
        tls=u.scheme=="https"
        port=443 if tls else 80
        destinos=socket.getaddrinfo(u.hostname,port,type=socket.SOCK_STREAM)
        if not destinos or any(not publica(d[4][0]) for d in destinos):
            raise ValueError("Destino de red no permitido.")
        cliente=http.client.HTTPConnection(u.hostname,port,timeout=5)
        try:
            for family,kind,proto,_,addr in sorted(destinos,key=lambda d:d[0]!=socket.AF_INET)[:3]:
                if cancelar.is_set() or monotonic()>=fin:
                    raise TimeoutError
                sock=socket.socket(family,kind,proto)
                try:
                    sock.settimeout(min(5,max(.1,fin-monotonic())))
                    sock.connect(addr)
                    cliente.sock=sock
                    break
                except OSError:
                    sock.close()
            if cliente.sock is None:
                raise ValueError("No se pudo conectar con la página.")
            if tls:
                cliente.sock=ssl.create_default_context().wrap_socket(cliente.sock,server_hostname=u.hostname)
            cliente.auto_open=False
            if cancelar.is_set():
                raise TimeoutError
            cliente.request("GET",u.path+("?"+u.query if u.query else ""),
                            headers={"Host":u.netloc,"User-Agent":"OmniIA/1.0",
                                     "Accept":"text/html,text/plain,application/xhtml+xml","Connection":"close"})
            with cliente.getresponse() as resp:
                if resp.status in (301,302,303,307,308) and resp.getheader("Location"):
                    nueva=valida(urljoin(url,resp.getheader("Location")))
                    if tls and not nueva.startswith("https://"):
                        raise ValueError("Redirección a HTTP rechazada.")
                    url=nueva
                    continue
                if resp.status!=200:
                    raise ValueError(f"Página no disponible (HTTP {resp.status}).")
                tipo=resp.headers.get_content_type()
                if tipo not in ("text/plain","text/html","application/xhtml+xml") or resp.getheader("Content-Encoding","identity")!="identity":
                    raise ValueError("El formato de esta página no es compatible.")
                buf=bytearray()
                while len(buf)<LIMITE:
                    if cancelar.is_set() or monotonic()>=fin:
                        raise TimeoutError
                    bloque=resp.read1(min(16384,LIMITE-len(buf)))
                    if not bloque:
                        break
                    buf.extend(bloque)
                charset=resp.headers.get_content_charset() or "utf-8"
                if charset not in ("utf-8","iso-8859-1","windows-1252","ascii"):
                    charset="utf-8"
                return url,buf.decode(charset,"replace"),tipo
        finally:
            cliente.close()
    raise ValueError("Demasiadas redirecciones.")


class Texto(HTMLParser):
    excluir={"style","script","noscript","svg","iframe","nav","footer","form","template","aside"}
    def __init__(self):
        super().__init__()
        self.omite=0
        self.titulo=False
        self.nombre=[]
        self.texto=[]

    def handle_starttag(self,tag,attrs):
        if tag in self.excluir:
            self.omite+=1
        if tag=="title":
            self.titulo=True

    def handle_endtag(self,tag):
        if tag in self.excluir:
            self.omite=max(self.omite-1,0)
        if tag=="title":
            self.titulo=False

    def handle_data(self,data):
        if not self.omite and data.strip():
            (self.nombre if self.titulo else self.texto).append(data.strip())


def leer(url,cancelar,consulta):
    final,html,tipo=descargar(url,cancelar)
    parser=Texto()
    if tipo=="text/plain":
        parser.texto=[html]
    else:
        parser.feed(html)
        parser.close()
    titulo=" ".join(" ".join(parser.nombre).split())[:110] or urlsplit(final).hostname
    texto=" ".join(" ".join(parser.texto).split())
    if len(texto)<55 or re.search(r"(captcha|just a moment|access denied|sign in to continue|verify you are human|enable javascript)",titulo+" "+texto[:120],re.I):
        raise ValueError("Sin texto público legible. Puede requerir inicio de sesión o JavaScript.")
    if len(texto)>1250:
        palabras=set(re.findall(r"\w{5,}",consulta.casefold()))
        tramos=[texto[i:i+540] for i in range(0,len(texto),540)]
        mejor=max(tramos[1:],key=lambda s:len(palabras.intersection(re.findall(r"\w+",s.casefold()))))
        texto=tramos[0]+" […] "+mejor+" […]"
    return {"titulo":titulo,"texto":texto},final
