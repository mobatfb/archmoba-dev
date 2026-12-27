"""Búsqueda externa. Solo se envía el texto de búsqueda, nunca el hilo de Omni IA."""
import json
import os
from html.parser import HTMLParser
from urllib.parse import urlsplit, parse_qs, urlencode, urljoin
from urllib.request import Request, HTTPRedirectHandler, build_opener
from .lector_web import valida


class SinRedirigir(HTTPRedirectHandler):
    def redirect_request(self,*args):
        return None


class Resultados(HTMLParser):
    def __init__(self):
        super().__init__()
        self.items=[]
        self.campo=None
        self.tag=None

    def handle_starttag(self,tag,attrs):
        a=dict(attrs)
        clases=a.get("class","").split()
        if "result__a" in clases:
            href=urljoin("https://html.duckduckgo.com",a.get("href",""))
            u=urlsplit(href)
            if u.hostname in ("duckduckgo.com","html.duckduckgo.com"):
                href=parse_qs(u.query).get("uddg",[""])[0]
            self.items.append({"url":href,"title":"","content":""})
            self.campo,self.tag="title",tag
        elif self.items and "result__snippet" in clases:
            self.campo,self.tag="content",tag

    def handle_endtag(self,tag):
        if tag==self.tag:
            self.campo=self.tag=None

    def handle_data(self,d):
        if self.campo:
            self.items[-1][self.campo]+=d


def buscar(consulta,cancelar):
    if cancelar.is_set():
        raise TimeoutError
    key=os.getenv("OMNI_OLLAMA_API_KEY","").strip()
    if key:
        req=Request("https://ollama.com/api/web_search",
                    json.dumps({"query":consulta,"max_results":4}).encode(),
                    headers={"Content-Type":"application/json","Authorization":"Bearer "+key})
    else:
        req=Request("https://html.duckduckgo.com/html/?"+urlencode({"q":consulta}),
                    headers={"User-Agent":"OmniIA/1.0","Accept":"text/html"})
    with build_opener(SinRedirigir()).open(req,timeout=8) as r:
        if r.status!=200:
            raise ValueError("El buscador no está disponible (HTTP %d)."%r.status)
        data=r.read(600000).decode("utf-8","replace")
    if key:
        items=json.loads(data).get("results",[])
    else:
        p=Resultados()
        p.feed(data)
        p.close()
        items=p.items
    usados=set()
    salida=[]
    for item in items:
        if cancelar.is_set():
            raise TimeoutError
        try:
            url=valida(item.get("url",""))
        except ValueError:
            continue
        titulo=" ".join(str(item.get("title","")).split())[:100]
        if not titulo or url in usados:
            continue
        usados.add(url)
        salida.append({"url":url,"titulo":titulo,"extracto":" ".join(str(item.get("content","")).split())[:240]})
        if len(salida)==3:
            break
    if not salida:
        raise ValueError("El buscador no devolvió resultados legibles.")
    return salida
