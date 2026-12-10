import { useEffect, useRef } from 'react'
import NavigatedViewer from 'bpmn-js/lib/NavigatedViewer'
import 'bpmn-js/dist/assets/diagram-js.css'
import 'bpmn-js/dist/assets/bpmn-font/css/bpmn-embedded.css'
import type { WorkflowHighlightData } from '@/types/workflow'

interface BpmnViewerProps {
  bpmnXml: string
  highlight?: WorkflowHighlightData | null
  height?: number
}

interface ViewerCanvas {
  zoom: (mode: string) => void
  addMarker: (elementId: string, marker: string) => void
}

export function BpmnViewer({ bpmnXml, highlight, height = 300 }: BpmnViewerProps) {
  const containerRef = useRef<HTMLDivElement | null>(null)

  useEffect(() => {
    const container = containerRef.current
    if (!container || !bpmnXml) return

    const viewer = new NavigatedViewer({ container })
    let cancelled = false

    void viewer.importXML(bpmnXml).then(() => {
      if (cancelled) return
      const canvas = viewer.get('canvas') as ViewerCanvas
      canvas.zoom('fit-viewport')

      if (highlight) {
        highlight.completedActivityIds.forEach((id) => {
          try {
            canvas.addMarker(id, 'iam-bpmn-completed')
          } catch {
            // ignore missing dynamic nodes
          }
        })
        highlight.completedFlowIds.forEach((id) => {
          try {
            canvas.addMarker(id, 'iam-bpmn-completed-flow')
          } catch {
            // ignore
          }
        })
        highlight.activeActivityIds.forEach((id) => {
          try {
            canvas.addMarker(id, 'iam-bpmn-active')
          } catch {
            // ignore
          }
        })
        highlight.rejectedActivityIds.forEach((id) => {
          try {
            canvas.addMarker(id, 'iam-bpmn-rejected')
          } catch {
            // ignore
          }
        })
      }
    }).catch(() => {
      // ignore invalid xml preview
    })

    return () => {
      cancelled = true
      viewer.destroy()
    }
  }, [bpmnXml, highlight])

  return (
    <div className="relative rounded-xl border border-slate-200 bg-slate-50/70 overflow-hidden">
      <style>{`
        .iam-bpmn-completed .djs-visual > :nth-child(1) {
          stroke: #16a34a !important;
          fill: #dcfce7 !important;
          stroke-width: 2.5px !important;
        }
        .iam-bpmn-completed-flow .djs-visual > :nth-child(1) {
          stroke: #16a34a !important;
          stroke-width: 2.5px !important;
        }
        .iam-bpmn-active .djs-visual > :nth-child(1) {
          stroke: #2563eb !important;
          fill: #dbeafe !important;
          stroke-width: 3px !important;
        }
        .iam-bpmn-rejected .djs-visual > :nth-child(1) {
          stroke: #dc2626 !important;
          fill: #fee2e2 !important;
          stroke-width: 3px !important;
        }
      `}</style>
      <div className="flex items-center justify-between border-b border-slate-200 bg-white px-3 py-1.5 text-xs text-slate-500">
        <span>BPMN 2.0 流程执行进度（滚轮缩放 / 拖拽平移）</span>
        <div className="flex items-center gap-3">
          <span className="inline-flex items-center gap-1">
            <span className="h-2.5 w-2.5 rounded-full bg-green-500" />
            已完成
          </span>
          <span className="inline-flex items-center gap-1">
            <span className="h-2.5 w-2.5 rounded-full bg-blue-500" />
            当前审批中
          </span>
          <span className="inline-flex items-center gap-1">
            <span className="h-2.5 w-2.5 rounded-full bg-red-500" />
            已驳回
          </span>
        </div>
      </div>
      <div ref={containerRef} style={{ height }} />
    </div>
  )
}
